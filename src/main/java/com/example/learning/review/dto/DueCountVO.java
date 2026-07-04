package com.example.learning.review.dto;

import java.time.LocalDate;

/**
 * 未来到期分布项：{date, count}。
 */
public record DueCountVO(LocalDate date, long count) {
}
