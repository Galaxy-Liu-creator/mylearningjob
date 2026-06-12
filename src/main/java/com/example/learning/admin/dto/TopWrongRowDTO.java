package com.example.learning.admin.dto;

/**
 * MyBatis 查询 DTO：高频错题聚合行（题目维度的错误次数与总作答次数）。
 */
public record TopWrongRowDTO(long questionId, long wrongCount, long totalCount) {
}
