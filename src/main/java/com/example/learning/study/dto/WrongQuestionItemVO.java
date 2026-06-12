package com.example.learning.study.dto;

import com.example.learning.question.entity.QuestionType;

import java.time.LocalDateTime;

/**
 * 契约 4.4 错题本列表项
 */
public record WrongQuestionItemVO(Long id, Long questionId, QuestionType type, String content,
                                  String categoryName, Integer wrongCount, LocalDateTime lastWrongAt,
                                  Integer resolved) {
}
