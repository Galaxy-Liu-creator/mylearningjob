package com.example.learning.resource.dto;

import com.example.learning.resource.entity.ResourceStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 学习资源VO
 */
public record ResourceVO(
        Long id,
        Long subjectId,
        Long categoryId,
        String title,
        String summary,
        Long sourceStoredFileId,
        boolean canEdit,
        boolean canDownloadSource,
        ResourceStatus status,
        List<ResourceBlockVO> blocks,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
