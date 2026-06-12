package com.example.learning.question.dto;

/**
 * 契约 3.4：SubmitResultVO = { recordId, correct(null=大题待自评), answer, referenceAnswer, analysis, userAnswer }
 */
public record SubmitResultVO(Long recordId, Boolean correct, String answer,
                             String referenceAnswer, String analysis, String userAnswer) {
}
