package com.example.learning.question.dto;

import com.example.learning.question.entity.QuestionType;

import java.time.LocalDateTime;

/**
 * 契约 0.5：QuestionBriefVO（content 纯文本截断 80 字，不含选项与答案）
 */
public record QuestionBriefVO(Long id, Long categoryId, String categoryName, QuestionType type,
                              String content, Integer difficulty, long answerCount,
                              LocalDateTime createdAt) {
}
