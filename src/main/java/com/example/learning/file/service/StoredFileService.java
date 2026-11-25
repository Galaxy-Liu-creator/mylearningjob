package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.FileCleanupControl;
import com.example.learning.file.entity.FileCleanupControlAudit;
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
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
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
public class StoredFileService {
    private static final Tika TIKA = new Tika();
    private static final DateTimeFormatter DATE_PATH = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    private static final Set<String> IMPORT_TYPES = Set.of(
            "application/pdf", "application/msword", "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "text/markdown");
    private static final Set<String> ASSISTANT_DOCUMENT_TYPES = Set.of(
            "application/pdf", "application/msword", "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "text/plain", "text/markdown", "application/rtf");
    private static final int MAX_CLEANUP_REPORT_PAGE = 1_000;
    private static final AvatarImageNormalizer AVATAR_NORMALIZER = new AvatarImageNormalizer();

    private final StoredFileRepository repository;
    private final FileStorage storage;
    private final FileSignatureVerifier signatureVerifier;
    private final MalwareScanner malwareScanner;
    private final FileAccessAuthorizer fileAccessAuthorizer;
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
    @Value("${app.upload.max-avatar-bytes:10485760}")
    private long maxAvatarBytes = 10L * 1024 * 1024;
    @Value("${app.upload.clamav.required:false}")
    private boolean malwareScanRequired;

    @Transactional
    public StoredFile uploadImage(Long ownerId, MultipartFile file) {
        return store(ownerId, file, StoredFile.Purpose.IMAGE, 5L * 1024 * 1024, IMAGE_TYPES, false);
    }

    @Transactional
    public StoredFile uploadAvatar(Long ownerId, MultipartFile file) {
        return store(ownerId, file, StoredFile.Purpose.IMAGE, maxAvatarBytes, IMAGE_TYPES, false, true);
    }

    /**
     * 将文档解析阶段提取出的重要配图落为受控私有图片文件（复用魔数校验与病毒扫描基线）。
     * 初始带 2 天临时过期标记；绑定导入任务/发布讲义后由引用检查与行锁清除过期时间。
     */
    @Transactional
    public StoredFile storeDerivedImage(Long ownerId, byte[] bytes, String originalName) {
        if (ownerId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (bytes == null || bytes.length == 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "派生图片内容为空");
        }
        long maxSize = 5L * 1024 * 1024;
        if (bytes.length > maxSize) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "文档内嵌图片超过 5 MB 上限");
        }
        try {
            String safeOriginalName = safeName(originalName);
            String mediaType = TIKA.detect(bytes, safeOriginalName);
            if (!IMAGE_TYPES.contains(mediaType) || !signatureVerifier.matches(bytes, mediaType)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "派生图片格式不受支持或签名不匹配");
            }
            StoredFile stored = new StoredFile();
            stored.setOwnerUserId(ownerId);
            stored.setPurpose(StoredFile.Purpose.IMAGE);
            stored.setOriginalName(safeOriginalName);
            stored.setStorageKey(objectKey(StoredFile.Purpose.IMAGE));
            stored.setDetectedMediaType(mediaType);
            stored.setSizeBytes((long) bytes.length);
            stored.setSha256(sha256(bytes));
            stored.setStatus(StoredFile.Status.QUARANTINED);
            stored.setVisibility(StoredFile.Visibility.PRIVATE);
            stored.setExpiresAt(LocalDateTime.now().plusDays(2));
            stored.setExpiryReason(StoredFile.ExpiryReason.TEMPORARY_IMPORT);
            repository.save(stored);
            storage.storeBytes(bytes, stored.getStorageKey());

            MalwareScanner.Result scan = malwareScanner.scan(storage.path(stored.getStorageKey()));
            if (scan == MalwareScanner.Result.INFECTED || (scan == MalwareScanner.Result.UNAVAILABLE && malwareScanRequired)) {
                stored.setStatus(StoredFile.Status.REJECTED);
                repository.save(stored);
                storage.delete(stored.getStorageKey());
                throw new BusinessException(ErrorCode.PARAM_ERROR,
                        scan == MalwareScanner.Result.INFECTED ? "文档内嵌图片安全扫描未通过" : "文件安全扫描暂时不可用");
            }
            stored.setStatus(StoredFile.Status.SAFE);
            return repository.save(stored);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "派生图片保存失败");
        }
    }

    @Transactional
    public StoredFile uploadImportDocument(Long ownerId, MultipartFile file) {
        return store(ownerId, file, StoredFile.Purpose.IMPORT_DOCUMENT, maxImportBytes, IMPORT_TYPES, true);
    }

    @Transactional
    public StoredFile uploadAssistantAttachment(Long ownerId, MultipartFile file) {
        return uploadAssistantAttachment(ownerId, null, file);
    }

    @Transactional
    public StoredFile uploadAssistantAttachment(Long ownerId, Long subjectId, MultipartFile file) {
        StoredFile stored = store(ownerId, file, StoredFile.Purpose.ASSISTANT_ATTACHMENT, maxAttachmentBytes,
                union(IMAGE_TYPES, ASSISTANT_DOCUMENT_TYPES), true);
        if (subjectId != null) {
            stored.setSubjectId(subjectId);
            stored = repository.save(stored);
        }
        return stored;
    }

    /**
     * 规范化媒体类型：仅对 `.md` / `.markdown` 后缀且内容被 Tika 识别为 Markdown 或纯文本的文件
     * 归并为标准 {@code text/markdown}；若 `.md` 伪装了二进制/HTML 等其他类型则直接拒绝，防止绕过白名单。
     */
    private static String detectAndNormalizeMediaType(byte[] bytes, String originalName, Set<String> allowedTypes) {
        String detected = TIKA.detect(bytes, originalName);
        boolean markdownExt = com.example.learning.document.service.MarkdownResourceParser.isMarkdownExtension(originalName);
        if (markdownExt && allowedTypes.contains("text/markdown")) {
            if ("text/markdown".equals(detected)
                    || "text/x-web-markdown".equals(detected)
                    || "text/plain".equals(detected)) {
                return "text/markdown";
            }
            return null;
        }
        if ("text/x-web-markdown".equals(detected) && allowedTypes.contains("text/markdown")) {
            return "text/markdown";
        }
        return detected;
    }

    /** 把字节数格式化成 "12.3 MB"，用于给用户可操作的拒绝理由。 */
    private static String megabytes(long bytes) {
        return String.format("%.1f MB", bytes / 1024.0 / 1024.0);
    }

    private StoredFile store(Long ownerId, MultipartFile file, StoredFile.Purpose purpose, long maxSize,
                             Set<String> allowedTypes, boolean temporary) {
        return store(ownerId, file, purpose, maxSize, allowedTypes, temporary, false);
    }

    private StoredFile store(Long ownerId, MultipartFile file, StoredFile.Purpose purpose, long maxSize,
                             Set<String> allowedTypes, boolean temporary, boolean normalizeAvatar) {
        if (file == null || file.isEmpty()) throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择上传文件");
        if (file.getSize() > maxSize) {
            if (purpose == StoredFile.Purpose.IMAGE) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, String.format(
                        "图片大小 %s 超过上限 %s，请压缩或裁剪图片后重试",
                        megabytes(file.getSize()), megabytes(maxSize)));
            }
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
            String originalName = safeName(file.getOriginalFilename());
            String mediaType = detectAndNormalizeMediaType(bytes, originalName, allowedTypes);
            if (mediaType == null || !allowedTypes.contains(mediaType) || !signatureVerifier.matches(bytes, mediaType)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "文件内容与允许的类型不匹配");
            }
            StoredFile stored = new StoredFile();
            stored.setOwnerUserId(ownerId);
            stored.setPurpose(purpose);
            stored.setOriginalName(originalName);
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
            if (normalizeAvatar) {
                try {
                    AvatarImageNormalizer.NormalizedAvatar normalized = AVATAR_NORMALIZER.normalize(
                            bytes, mediaType, stored.getOriginalName());
                    if (normalized.bytes() != bytes) {
                        storage.storeBytes(normalized.bytes(), stored.getStorageKey());
                        stored.setOriginalName(safeName(normalized.originalName()));
                        stored.setDetectedMediaType(normalized.mediaType());
                        stored.setSizeBytes((long) normalized.bytes().length);
                        stored.setSha256(sha256(normalized.bytes()));
                    }
                } catch (BusinessException e) {
                    stored.setStatus(StoredFile.Status.REJECTED);
                    repository.save(stored);
                    storage.delete(stored.getStorageKey());
                    throw e;
                }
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

    /**
     * 建立首个业务引用前锁定 stored_file，并在同一事务内取消临时过期标记。
     * 调用方必须在自己的事务内完成引用写入，和清理逐项事务形成同一行锁边界。
     */
    @Transactional
    public StoredFile requireSafeAndRetainForReference(Long id, Long actorId, StoredFile.Purpose purpose,
                                                       boolean privilegedActor) {
        StoredFile file = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (file.getStatus() != StoredFile.Status.SAFE || file.getPurpose() != purpose) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "文件尚未通过安全检查或用途不匹配");
        }
        if (!privilegedActor && !file.getOwnerUserId().equals(actorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        file.setExpiresAt(null);
        file.setExpiryReason(null);
        return repository.save(file);
    }

    /** 在新增题目或资源来源引用前取得与清理器相同的 stored_file 行锁。 */
    @Transactional
    public StoredFile lockForBusinessReference(Long id) {
        StoredFile file = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));
        if (file.getStatus() != StoredFile.Status.SAFE) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "文件尚未通过安全检查");
        }
        file.setExpiresAt(null);
        file.setExpiryReason(null);
        return repository.save(file);
    }

    @Transactional
    public void retain(Long id, Long actorId) {
        StoredFile file = repository.findByIdForUpdate(id)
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
        FileCleanupControl control = cleanupControlRepository.findByIdForUpdate(FileCleanupControl.SINGLETON_ID)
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
