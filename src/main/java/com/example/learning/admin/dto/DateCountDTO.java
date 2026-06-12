package com.example.learning.admin.dto;

import java.time.LocalDate;

/**
 * MyBatis 查询 DTO：按日聚合的计数行（注册趋势 / 答题趋势共用）。
 */
public record DateCountDTO(LocalDate date, long count) {
}
