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
        LocalDateTime updatedAt,
        ReadingBookmarkVO readingBookmark,
        boolean rawMarkdown
) {
    public ResourceVO(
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
        this(id, subjectId, categoryId, title, summary, sourceStoredFileId, canEdit,
                canDownloadSource, status, blocks, createdAt, updatedAt, null, false);
    }

    public ResourceVO(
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
            LocalDateTime updatedAt,
            ReadingBookmarkVO readingBookmark
    ) {
        this(id, subjectId, categoryId, title, summary, sourceStoredFileId, canEdit,
                canDownloadSource, status, blocks, createdAt, updatedAt, readingBookmark, false);
    }

    /** 上次离开时的续读书签位置（用于未读完讲义的继续阅读导向提示） */
    public record ReadingBookmarkVO(
            int blockSort,
            int totalBlocks,
            double scrollRatio,
            boolean completed,
            LocalDateTime lastReadAt
    ) {
    }
}
