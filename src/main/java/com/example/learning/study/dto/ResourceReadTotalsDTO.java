package com.example.learning.study.dto;

/**
 * MyBatis 聚合 DTO：累计已读讲义数 / 今日已读讲义数 / 累计有效阅读时长（秒）
 */
public record ResourceReadTotalsDTO(
        long totalResourcesRead,
        long todayResourcesRead,
        long totalReadSeconds
) {
}
