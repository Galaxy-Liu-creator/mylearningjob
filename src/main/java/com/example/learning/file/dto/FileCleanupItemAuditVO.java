package com.example.learning.file.dto;

import java.time.LocalDateTime;

/** 管理员可见的清理项审计；仅保留既有的脱敏摘要。 */
public record FileCleanupItemAuditVO(
        Long id,
        Long storedFileId,
        String fileStatus,
        String expiryReason,
        String referenceState,
        String action,
        String redactedSummary,
        String errorCategory,
        LocalDateTime createdAt) {
}
