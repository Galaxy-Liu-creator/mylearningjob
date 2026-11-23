package com.example.learning.document.dto;

import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import java.time.LocalDateTime;

public record ImportReviewVO(Long taskId, Long ownerUserId, String fileName, ImportType importType,
        Long subjectId, String subjectName, Long subjectApplicationId, String subjectReviewStatus,
        Long categoryId, String requestedCategoryName, TaskStatus status, String reviewReason,
        Long version, LocalDateTime createdAt) {}
