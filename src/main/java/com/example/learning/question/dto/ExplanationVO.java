package com.example.learning.question.dto;

import com.example.learning.ai.dto.AnswerExplanationResult;

/**
 * AI解析VO
 */
public record ExplanationVO(
        Long id,
        Long questionId,
        String userAnswer,
        String correctAnswer,
        AnswerExplanationResult explanation
) {
}
