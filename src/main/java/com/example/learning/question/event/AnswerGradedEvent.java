package com.example.learning.question.event;

/**
 * 判分完成事件：question 模块发布，study 模块监听以维护错题本（解耦，question 不依赖 study）。
 *
 * @param correct true 对 / false 错（大题自评后亦为布尔值）
 */
public record AnswerGradedEvent(Long userId, Long questionId, Long recordId, Boolean correct) {
}
