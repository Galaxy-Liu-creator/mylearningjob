package com.example.learning.question.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 契约 3.5 请求体：{ correct: boolean }
 */
public record SelfGradeRequest(@NotNull(message = "correct不能为空") Boolean correct) {
}
