package com.example.learning.document.dto;

import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;

import java.time.LocalDateTime;

/**
 * 导入任务VO
 */
public record ImportTaskVO(
        Long id,
        Long ownerUserId,
        Long reviewerUserId,
        Long storedFileId,
        String fileName,
        String fileType,
        ImportType importType,
        Long subjectId,
        Long categoryId,
        TaskStatus status,
        String errorMessage,
        String aiResult,
        Long version,
        boolean canEdit,
        boolean canPublish,
        boolean legacyFrozen,
        LocalDateTime publishedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Long subjectApplicationId,
        String subjectName,
        String subjectReviewStatus,
        String requestedCategoryName,
        String reviewReason,
        boolean canResubmit
) {
}
