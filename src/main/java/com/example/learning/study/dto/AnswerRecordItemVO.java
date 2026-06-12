package com.example.learning.study.dto;

import com.example.learning.question.entity.QuestionType;

import java.time.LocalDateTime;

/**
 * 契约 4.6 答题历史列表项
 */
public record AnswerRecordItemVO(Long id, Long questionId, QuestionType type, String content,
                                 Boolean correct, String userAnswer, Integer timeSpent,
                                 LocalDateTime createdAt) {
}
