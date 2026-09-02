package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.FileCleanupControl;
import com.example.learning.file.entity.FileCleanupControlAudit;
import com.example.learning.file.entity.FileCleanupItemAudit;
import com.example.learning.file.entity.FileCleanupRun;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.entity.StoredFilePublicationAudit;
import com.example.learning.file.repository.FileCleanupControlRepository;
import com.example.learning.file.repository.FileCleanupControlAuditRepository;
import com.example.learning.file.repository.FileCleanupItemAuditRepository;
import com.example.learning.file.repository.FileCleanupRunRepository;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.file.repository.StoredFilePublicationAuditRepository;
import com.example.learning.file.dto.FileCleanupItemAuditVO;
import com.example.learning.file.dto.FileCleanupRunVO;
import com.example.learning.security.AuthUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import io.micrometer.core.instrument.MeterRegistry;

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
    private static final int MAX_CLEANUP_REPORT_PAGE = 10_000;

    private final StoredFileRepository repository;
    private final FileStorage storage;
    private final FileSignatureVerifier signatureVerifier;
    private final MalwareScanner malwareScanner;
    private final FileAccessAuthorizer fileAccessAuthorizer;
    private final FileReferenceChecker fileReferenceChecker;
    private final StoredFilePublicationAuditRepository publicationAuditRepository;
    private final FileCleanupControlRepository cleanupControlRepository;
    private final FileCleanupControlAuditRepository cleanupControlAuditRepository;
    private final FileCleanupRunRepository cleanupRunRepository;
    private final FileCleanupItemAuditRepository cleanupItemAuditRepository;
    private final MeterRegistry meterRegistry;

    @Value("${app.upload.max-daily-bytes:209715200}")
    private long maxDailyBytes;
    @Value("${app.upload.max-import-bytes:20971520}")
    private long maxImportBytes;
    @Value("${app.upload.max-attachment-bytes:20971520}")
    private long maxAttachmentBytes;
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
        return store(ownerId, file, StoredFile.Purpose.IMPORT_DOCUMENT, maxImportBytes, IMPORT_TYPES, true);
    }

    @Transactional
    public StoredFile uploadAssistantAttachment(Long ownerId, MultipartFile file) {
        return store(ownerId, file, StoredFile.Purpose.ASSISTANT_ATTACHMENT, maxAttachmentBytes,
                union(IMAGE_TYPES, ASSISTANT_DOCUMENT_TYPES), true);
    }

    /** 把字节数格式化成 "12.3 MB"，用于给用户可操作的拒绝理由。 */
    private static String megabytes(long bytes) {
        return String.format("%.1f MB", bytes / 1024.0 / 1024.0);
    }

    private StoredFile store(Long ownerId, MultipartFile file, StoredFile.Purpose purpose, long maxSize,
                             Set<String> allowedTypes, boolean temporary) {
        if (file == null || file.isEmpty()) throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择上传文件");
        if (file.getSize() > maxSize) {
            // 本项目不实现分片上传：超限文件由用户按章节拆分后分别导入。
            // 错误消息必须同时给出实际大小、上限和下一步动作，否则用户无从判断该怎么办。
            throw new BusinessException(ErrorCode.PARAM_ERROR, String.format(
                    "文件大小 %s 超过上限 %s，请按章节或页码拆分为多个文件后分别上传",
                    megabytes(file.getSize()), megabytes(maxSize)));
        }
        long uploadedToday = repository.sumUploadedSince(ownerId, LocalDate.now().atStartOfDay());
        if (uploadedToday + file.getSize() > maxDailyBytes) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, String.format(
                    "今日上传额度已用完（上限 %s/天），请明日再试或减少单次上传体积",
                    megabytes(maxDailyBytes)));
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
            stored.setVisibility(StoredFile.Visibility.PRIVATE);
            if (temporary) {
                stored.setExpiresAt(LocalDateTime.now().plusDays(2));
                stored.setExpiryReason(purpose == StoredFile.Purpose.IMPORT_DOCUMENT
                        ? StoredFile.ExpiryReason.TEMPORARY_IMPORT
                        : StoredFile.ExpiryReason.TEMPORARY_ASSISTANT);
            }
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
    public StoredFile requireSafe(Long id, Long actorId, StoredFile.Purpose purpose, boolean privilegedActor) {
        StoredFile file = repository.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (file.getStatus() != StoredFile.Status.SAFE || file.getPurpose() != purpose) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "文件尚未通过安全检查或用途不匹配");
        }
        if (!privilegedActor && !file.getOwnerUserId().equals(actorId)) throw new BusinessException(ErrorCode.FORBIDDEN);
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
        file.setExpiryReason(null);
        repository.save(file);
    }

    @Transactional(readOnly = true)
    public Downloadable downloadPrivate(Long id, AuthUser actor) {
        StoredFile file = repository.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (file.getStatus() != StoredFile.Status.SAFE) throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在");
        if (actor == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (!fileAccessAuthorizer.canRead(file, actor)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return new Downloadable(file, storage.load(file.getStorageKey()));
    }

    @Transactional(readOnly = true)
    public Downloadable downloadPublicImage(Long id) {
        StoredFile file = repository.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (file.getStatus() != StoredFile.Status.SAFE
                || file.getPurpose() != StoredFile.Purpose.IMAGE
                || file.getVisibility() != StoredFile.Visibility.PUBLISHED_PUBLIC) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在");
        }
        return new Downloadable(file, storage.load(file.getStorageKey()));
    }

    @Transactional
    public PublicationResult updatePublication(Long id, boolean published, String referenceType, Long referenceId,
                                               String reason, AuthUser actor) {
        StoredFile file = repository.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (file.getStatus() != StoredFile.Status.SAFE || file.getPurpose() != StoredFile.Purpose.IMAGE) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "只有已通过安全扫描的图片可以变更公开状态");
        }
        StoredFile.Visibility next = published ? StoredFile.Visibility.PUBLISHED_PUBLIC : StoredFile.Visibility.PRIVATE;
        if (file.getVisibility() == next) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "文件已处于目标公开状态");
        }
        file.setVisibility(next);
        repository.save(file);

        StoredFilePublicationAudit audit = new StoredFilePublicationAudit();
        audit.setStoredFileId(file.getId());
        audit.setAction(published ? StoredFilePublicationAudit.Action.PUBLISH : StoredFilePublicationAudit.Action.REVOKE);
        audit.setActorUserId(actor.id());
        audit.setReferenceType(referenceType.trim());
        audit.setReferenceId(referenceId);
        audit.setReason(reason.trim());
        publicationAuditRepository.save(audit);
        return new PublicationResult(file.getId(), file.getVisibility(),
                published ? "/api/public/files/" + file.getId() : null);
    }

    /**
     * 判断当前公开状态是否由指定业务关联持有。用于撤销前拒绝未知或共享的关联，
     * 避免某个业务误撤销另一业务正在使用的公开图片。
     */
    @Transactional(readOnly = true)
    public boolean isCurrentPublicationForReference(Long fileId, String referenceType, Long referenceId) {
        return publicationAuditRepository.findFirstByStoredFileIdOrderByCreatedAtDescIdDesc(fileId)
                .map(audit -> audit.getAction() == StoredFilePublicationAudit.Action.PUBLISH
                        && referenceType.equals(audit.getReferenceType())
                        && referenceId.equals(audit.getReferenceId()))
                .orElse(false);
    }

    public record Downloadable(StoredFile metadata, Resource resource) {}

    public record PublicationResult(Long fileId, StoredFile.Visibility visibility, String publicUrl) {}

    @Transactional(readOnly = true)
    public CleanupControlView getCleanupControl() {
        FileCleanupControl control = cleanupControlRepository.findById(FileCleanupControl.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("文件清理控制记录缺失"));
        return new CleanupControlView(Boolean.TRUE.equals(control.getEnabled()), control.getUpdatedAt(),
                control.getUpdatedByUserId(), control.getReason());
    }

    @Transactional
    public CleanupControlView updateCleanupControl(boolean enabled, String reason, AuthUser actor) {
        FileCleanupControl control = cleanupControlRepository.findById(FileCleanupControl.SINGLETON_ID)
                .orElseGet(FileCleanupControl::new);
        control.setEnabled(enabled);
        control.setUpdatedByUserId(actor.id());
        control.setReason(reason.trim());
        control = cleanupControlRepository.save(control);
        FileCleanupControlAudit audit = new FileCleanupControlAudit();
        audit.setAction(enabled ? FileCleanupControlAudit.Action.RESUME : FileCleanupControlAudit.Action.PAUSE);
        audit.setActorUserId(actor.id());
        audit.setReason(reason.trim());
        cleanupControlAuditRepository.save(audit);
        meterRegistry.counter("security.file_cleanup.control_changes", "enabled", Boolean.toString(enabled)).increment();
        return new CleanupControlView(Boolean.TRUE.equals(control.getEnabled()), control.getUpdatedAt(),
                control.getUpdatedByUserId(), control.getReason());
    }

    public record CleanupControlView(boolean enabled, LocalDateTime updatedAt, Long updatedByUserId, String reason) {}

    /**
     * 只读清理运行报告。限制每次返回数量，避免管理端一次加载完整审计历史。
     */
    @Transactional(readOnly = true)
    public List<FileCleanupRunVO> listCleanupRuns(int requestedPage, int requestedLimit) {
        int page = boundedReportPage(requestedPage);
        int limit = boundedReportLimit(requestedLimit);
        return cleanupRunRepository.findByOrderByStartedAtDescIdDesc(PageRequest.of(page, limit)).stream()
                .map(run -> new FileCleanupRunVO(
                        run.getId(), Boolean.TRUE.equals(run.getDryRun()), run.getRunStatus(),
                        run.getCandidateCount(), run.getProtectedCount(), run.getDeletedCount(), run.getFailedCount(),
                        run.getCandidateBytes(), run.getProtectedBytes(), run.getReclaimedBytes(),
                        run.getStartedAt(), run.getFinishedAt()))
                .toList();
    }

    /**
     * 只读清理项审计。调用前验证运行存在，避免通过空列表模糊有效运行与未知运行。
     */
    @Transactional(readOnly = true)
    public List<FileCleanupItemAuditVO> listCleanupItems(Long runId, int requestedPage, int requestedLimit) {
        if (runId == null || runId <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "清理运行 ID 非法");
        }
        if (!cleanupRunRepository.existsById(runId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "清理运行不存在");
        }
        int page = boundedReportPage(requestedPage);
        int limit = boundedReportLimit(requestedLimit);
        return cleanupItemAuditRepository.findByRunIdOrderByIdAsc(runId, PageRequest.of(page, limit)).stream()
                .map(item -> new FileCleanupItemAuditVO(
                        item.getId(), item.getStoredFileId(), item.getFileStatus(), item.getExpiryReason(),
                        item.getReferenceState(), item.getAction(), item.getRedactedSummary(),
                        item.getErrorCategory(), item.getCreatedAt()))
                .toList();
    }

    @Scheduled(cron = "${app.upload.cleanup.cron:0 30 3 * * *}")
    @Transactional
    public void cleanupExpired() {
        if (!cleanupEnabled()) {
            log.info("security_audit=file_cleanup skipped=disabled");
            return;
        }
        FileCleanupRun run = new FileCleanupRun();
        run.setDryRun(cleanupDryRun);
        run.setRunStatus(FileCleanupRun.RunStatus.RUNNING);
        run = cleanupRunRepository.save(run);

        LocalDateTime before = LocalDateTime.now();
        LocalDateTime lastExpiresAt = null;
        long lastId = 0L;
        int candidates = 0;
        int protectedCount = 0;
        int deleted = 0;
        int failed = 0;
        long candidateBytes = 0L;
        long protectedBytes = 0L;
        long reclaimedBytes = 0L;
        Pageable batch = PageRequest.of(0, 200);
        boolean continueCleanup = true;
        try {
            while (continueCleanup && cleanupEnabled()) {
                List<StoredFile> expired = repository.findNextExpired(
                        List.of(StoredFile.Status.QUARANTINED, StoredFile.Status.REJECTED, StoredFile.Status.SAFE),
                        before, lastExpiresAt, lastId, batch);
                if (expired.isEmpty()) {
                    break;
                }
                for (StoredFile file : expired) {
                    lastExpiresAt = file.getExpiresAt();
                    lastId = file.getId();
                    if (!cleanupEnabled()) {
                        continueCleanup = false;
                        break;
                    }
                    candidates++;
                    candidateBytes += file.getSizeBytes();
                    FileReferenceChecker.ReferenceState referenceState = fileReferenceChecker.referenceState(file.getId());
                    if (referenceState != FileReferenceChecker.ReferenceState.NONE) {
                        protectedCount++;
                        protectedBytes += file.getSizeBytes();
                        auditCleanupItem(run.getId(), file, referenceState.name(), "PROTECTED", null);
                        continue;
                    }
                    if (cleanupDryRun) {
                        auditCleanupItem(run.getId(), file, referenceState.name(), "DRY_RUN", null);
                        continue;
                    }
                    try {
                        storage.delete(file.getStorageKey());
                        file.setStatus(StoredFile.Status.DELETED);
                        repository.save(file);
                        deleted++;
                        reclaimedBytes += file.getSizeBytes();
                        auditCleanupItem(run.getId(), file, referenceState.name(), "DELETED", null);
                    } catch (RuntimeException e) {
                        failed++;
                        auditCleanupItem(run.getId(), file, referenceState.name(), "FAILED", e.getClass().getSimpleName());
                        log.warn("security_audit=file_cleanup_delete_failed fileId={} errorType={}",
                                file.getId(), e.getClass().getSimpleName());
                    }
                }
                if (expired.size() < 200) {
                    break;
                }
            }
            run.setRunStatus(FileCleanupRun.RunStatus.COMPLETED);
        } catch (RuntimeException e) {
            failed++;
            run.setRunStatus(FileCleanupRun.RunStatus.FAILED);
            log.error("security_audit=file_cleanup_run_failed errorType={}", e.getClass().getSimpleName());
        }
        run.setCandidateCount(candidates);
        run.setProtectedCount(protectedCount);
        run.setDeletedCount(deleted);
        run.setFailedCount(failed);
        run.setCandidateBytes(candidateBytes);
        run.setProtectedBytes(protectedBytes);
        run.setReclaimedBytes(reclaimedBytes);
        run.setFinishedAt(LocalDateTime.now());
        cleanupRunRepository.save(run);
        meterRegistry.counter("security.file_cleanup.candidates").increment(candidates);
        meterRegistry.counter("security.file_cleanup.protected").increment(protectedCount);
        meterRegistry.counter("security.file_cleanup.deleted").increment(deleted);
        meterRegistry.counter("security.file_cleanup.failed").increment(failed);
        meterRegistry.counter("security.file_cleanup.candidate_bytes").increment(candidateBytes);
        meterRegistry.counter("security.file_cleanup.protected_bytes").increment(protectedBytes);
        meterRegistry.counter("security.file_cleanup.reclaimed_bytes").increment(reclaimedBytes);
        log.info("security_audit=file_cleanup runId={} dryRun={} candidates={} protected={} deleted={} failed={} candidateBytes={} reclaimedBytes={}",
                run.getId(), cleanupDryRun, candidates, protectedCount, deleted, failed, candidateBytes, reclaimedBytes);
    }

    private boolean cleanupEnabled() {
        return cleanupControlRepository.findById(FileCleanupControl.SINGLETON_ID)
                .map(control -> Boolean.TRUE.equals(control.getEnabled()))
                .orElse(false);
    }

    private int boundedReportLimit(int requestedLimit) {
        if (requestedLimit < 1 || requestedLimit > 100) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "报告数量必须在 1 到 100 之间");
        }
        return requestedLimit;
    }

    private int boundedReportPage(int requestedPage) {
        if (requestedPage < 0 || requestedPage > MAX_CLEANUP_REPORT_PAGE) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "报告页码超出范围");
        }
        return requestedPage;
    }

    private void auditCleanupItem(Long runId, StoredFile file, String referenceState, String action, String errorCategory) {
        FileCleanupItemAudit audit = new FileCleanupItemAudit();
        audit.setRunId(runId);
        audit.setStoredFileId(file.getId());
        audit.setFileStatus(file.getStatus().name());
        audit.setExpiryReason(file.getExpiryReason() == null ? null : file.getExpiryReason().name());
        audit.setReferenceState(referenceState);
        audit.setAction(action);
        audit.setRedactedSummary("purpose=" + file.getPurpose().name() + ";sizeBucket=" + sizeBucket(file.getSizeBytes()));
        audit.setErrorCategory(errorCategory);
        cleanupItemAuditRepository.save(audit);
    }

    private String sizeBucket(long bytes) {
        if (bytes < 1_024L * 1_024L) {
            return "lt1MiB";
        }
        if (bytes < 10L * 1_024L * 1_024L) {
            return "1to10MiB";
        }
        return "gte10MiB";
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
