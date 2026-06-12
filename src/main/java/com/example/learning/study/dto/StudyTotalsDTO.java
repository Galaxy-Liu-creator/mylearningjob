package com.example.learning.study.dto;

/**
 * MyBatis 查询 DTO：个人统计一次聚合出 总答题 / 总正确 / 今日答题（单趟扫描）。
 */
public record StudyTotalsDTO(long totalAnswered, long totalCorrect, long todayAnswered) {
}
