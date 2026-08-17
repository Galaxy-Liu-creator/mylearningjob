package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class StoredFileService {
    private static final Tika TIKA = new Tika();
    private static final DateTimeFormatter DATE_PATH = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    private static final Set<String> IMPORT_TYPES = Set.of(
            "application/pdf", "application/msword", "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation");
    private static final Set<String> ASSISTANT_DOCUMENT_TYPES = Set.of(
            "application/pdf", "application/msword", "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "text/plain", "text/markdown", "application/rtf");

    private final StoredFileRepository repository;
    private final FileStorage storage;
    private final FileSignatureVerifier signatureVerifier;
    private final MalwareScanner malwareScanner;

    @Value("${app.upload.max-daily-bytes:52428800}")
    private long maxDailyBytes;
    @Value("${app.upload.clamav.required:false}")
    private boolean malwareScanRequired;
    @Value("${app.upload.cleanup.dry-run:true}")
    private boolean cleanupDryRun;

    @Transactional
    public StoredFile uploadImage(Long ownerId, MultipartFile file) {
        return store(ownerId, file, StoredFile.Purpose.IMAGE, 5L * 1024 * 1024, IMAGE_TYPES, false);
    }

    @Transactional
    public StoredFile uploadImportDocument(Long ownerId, MultipartFile file) {
        return store(ownerId, file, StoredFile.Purpose.IMPORT_DOCUMENT, 10L * 1024 * 1024, IMPORT_TYPES, true);
    }

    @Transactional
    public StoredFile uploadAssistantAttachment(Long ownerId, MultipartFile file) {
        return store(ownerId, file, StoredFile.Purpose.ASSISTANT_ATTACHMENT, 10L * 1024 * 1024,
                union(IMAGE_TYPES, ASSISTANT_DOCUMENT_TYPES), true);
    }

    private StoredFile store(Long ownerId, MultipartFile file, StoredFile.Purpose purpose, long maxSize,
                             Set<String> allowedTypes, boolean temporary) {
        if (file == null || file.isEmpty()) throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择上传文件");
        if (file.getSize() > maxSize) throw new BusinessException(ErrorCode.PARAM_ERROR, "文件大小超过限制");
        long uploadedToday = repository.sumUploadedSince(ownerId, LocalDate.now().atStartOfDay());
        if (uploadedToday + file.getSize() > maxDailyBytes) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "今日上传额度已用完");
        }
        try {
            byte[] bytes = file.getBytes();
            String mediaType = TIKA.detect(bytes, safeName(file.getOriginalFilename()));
            if (!allowedTypes.contains(mediaType) || !signatureVerifier.matches(bytes, mediaType)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "文件内容与允许的类型不匹配");
            }
            StoredFile stored = new StoredFile();
            stored.setOwnerUserId(ownerId);
            stored.setPurpose(purpose);
            stored.setOriginalName(safeName(file.getOriginalFilename()));
            stored.setStorageKey(objectKey(purpose));
            stored.setDetectedMediaType(mediaType);
            stored.setSizeBytes(file.getSize());
            stored.setSha256(sha256(bytes));
            stored.setStatus(StoredFile.Status.QUARANTINED);
            if (temporary) stored.setExpiresAt(LocalDateTime.now().plusDays(2));
            repository.save(stored);
            storage.storeAs(file, stored.getStorageKey());

            MalwareScanner.Result scan = malwareScanner.scan(storage.path(stored.getStorageKey()));
            if (scan == MalwareScanner.Result.INFECTED || (scan == MalwareScanner.Result.UNAVAILABLE && malwareScanRequired)) {
                stored.setStatus(StoredFile.Status.REJECTED);
                repository.save(stored);
                storage.delete(stored.getStorageKey());
                throw new BusinessException(ErrorCode.PARAM_ERROR,
                        scan == MalwareScanner.Result.INFECTED ? "文件安全扫描未通过" : "文件安全扫描暂时不可用");
            }
            stored.setStatus(StoredFile.Status.SAFE);
            return repository.save(stored);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件处理失败");
        }
    }

    @Transactional(readOnly = true)
    public StoredFile requireSafe(Long id, Long actorId, StoredFile.Purpose purpose, boolean admin) {
        StoredFile file = repository.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (file.getStatus() != StoredFile.Status.SAFE || file.getPurpose() != purpose) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "文件尚未通过安全检查或用途不匹配");
        }
        if (!admin && !file.getOwnerUserId().equals(actorId)) throw new BusinessException(ErrorCode.FORBIDDEN);
        return file;
    }

    @Transactional
    public void retain(Long id, Long actorId) {
        StoredFile file = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (!file.getOwnerUserId().equals(actorId) || file.getStatus() != StoredFile.Status.SAFE) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        file.setExpiresAt(null);
        repository.save(file);
    }

    @Transactional(readOnly = true)
    public Downloadable download(Long id, Long actorId, boolean admin) {
        StoredFile file = repository.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (file.getStatus() != StoredFile.Status.SAFE) throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在");
        boolean sharedImage = file.getPurpose() == StoredFile.Purpose.IMAGE;
        if (!admin && !sharedImage && (actorId == null || !file.getOwnerUserId().equals(actorId))) {
            throw new BusinessException(actorId == null ? ErrorCode.UNAUTHORIZED : ErrorCode.FORBIDDEN);
        }
        return new Downloadable(file, storage.load(file.getStorageKey()));
    }

    public record Downloadable(StoredFile metadata, Resource resource) {}

    @Scheduled(cron = "${app.upload.cleanup.cron:0 30 3 * * *}")
    @Transactional
    public void cleanupExpired() {
        List<StoredFile> expired = repository.findTop200ByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(
                List.of(StoredFile.Status.QUARANTINED, StoredFile.Status.REJECTED, StoredFile.Status.SAFE), LocalDateTime.now());
        int deleted = 0;
        for (StoredFile file : expired) {
            if (!cleanupDryRun) {
                storage.delete(file.getStorageKey());
                file.setStatus(StoredFile.Status.DELETED);
                repository.save(file);
                deleted++;
            }
        }
        log.info("security_audit=file_cleanup dryRun={} candidates={} deleted={}", cleanupDryRun, expired.size(), deleted);
    }

    private String objectKey(StoredFile.Purpose purpose) {
        return purpose.name().toLowerCase() + "/" + LocalDate.now().format(DATE_PATH) + "/" + UUID.randomUUID();
    }

    private String safeName(String value) {
        if (value == null || value.isBlank()) return "unnamed";
        String normalized = value.replace('\\', '/');
        String name = normalized.substring(normalized.lastIndexOf('/') + 1).replaceAll("[\\r\\n\\u0000]", "_");
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private Set<String> union(Set<String> first, Set<String> second) {
        java.util.HashSet<String> values = new java.util.HashSet<>(first);
        values.addAll(second);
        return Set.copyOf(values);
    }
}
