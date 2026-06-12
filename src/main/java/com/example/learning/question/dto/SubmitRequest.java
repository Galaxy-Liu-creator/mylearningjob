package com.example.learning.question.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 契约 3.4 请求体：{ userAnswer, timeSpent? }
 */
public record SubmitRequest(
        @NotBlank(message = "作答内容不能为空") String userAnswer,
        @PositiveOrZero(message = "耗时不能为负数") Integer timeSpent) {
}
