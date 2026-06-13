package com.example.learning.question.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 请求AI解析请求
 */
public record ExplainAnswerRequest(
        @NotBlank(message = "用户答案不能为空")
        String userAnswer,

        Long recordId
) {
}
