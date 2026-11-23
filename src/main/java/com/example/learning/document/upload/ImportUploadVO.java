package com.example.learning.document.upload;

import com.example.learning.document.entity.ImportType;
import java.time.LocalDateTime;

public record ImportUploadVO(Long id,String requestId,String fileName,long sizeBytes,ImportType importType,
    Long subjectId,String subjectName,Long categoryId,String status,String phase,Long taskId,boolean canPreview,
    String errorMessage,String failureStage,LocalDateTime createdAt,LocalDateTime updatedAt,
    Long subjectApplicationId,String subjectReviewStatus,String requestedCategoryName,String reviewReason) {}
