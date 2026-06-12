package com.example.learning.document.dto;

import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;

import java.time.LocalDateTime;

/**
 * 导入任务VO
 */
public record ImportTaskVO(
        Long id,
        String fileName,
        String fileUrl,
        String fileType,
        ImportType importType,
        Long subjectId,
        Long categoryId,
        TaskStatus status,
        String errorMessage,
        String aiResult,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
