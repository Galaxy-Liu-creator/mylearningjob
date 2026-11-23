package com.example.learning.study.dto;

import java.time.LocalDateTime;

/**
 * 按讲义汇总的阅读学习记录（供学习总览最近学习与学习记录页展示）
 */
public record ResourceReadSummaryVO(
        Long resourceId,
        Long subjectId,
        String subjectName,
        String title,
        long totalReadSeconds,
        long readDays,
        int maxBlockSort,
        int totalBlocks,
        LocalDateTime lastReadAt
) {
}
