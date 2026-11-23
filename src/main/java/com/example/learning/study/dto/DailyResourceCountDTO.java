package com.example.learning.study.dto;

import java.time.LocalDate;

/**
 * MyBatis 聚合 DTO：单日阅读的去重讲义份数
 */
public record DailyResourceCountDTO(
        LocalDate date,
        long resourceCount
) {
}
