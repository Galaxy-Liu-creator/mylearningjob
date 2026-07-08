package com.example.learning.study.dto;

import java.time.LocalDateTime;

/**
 * 学习记录「按套题分组」汇总项。
 * taskId 为 null 表示「散题」（未归入任何已发布套题的题目）。
 */
public record RecordSetGroupVO(Long taskId, String name, long recordCount, long correctCount,
                               LocalDateTime lastAt) {
}
