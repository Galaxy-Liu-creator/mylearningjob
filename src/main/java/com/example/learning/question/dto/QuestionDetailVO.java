package com.example.learning.question.dto;

import com.example.learning.question.entity.QuestionType;

import java.util.List;

/**
 * 契约 0.5：QuestionDetailVO（practice 模式下 answer/referenceAnswer/analysis 一律为 null）
 */
public record QuestionDetailVO(Long id, Long categoryId, String categoryName, QuestionType type,
                               String content, List<OptionVO> options, Integer difficulty,
                               boolean favorite, String answer, String referenceAnswer,
                               String analysis) {
}
