package com.example.learning.admin.dto;

import com.example.learning.question.dto.OptionVO;
import com.example.learning.question.entity.QuestionType;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 契约 5.1：AdminQuestionVO = QuestionDetailVO 去掉 favorite + { status, createdAt, updatedAt }（answer 等始终返回）
 */
public record AdminQuestionVO(Long id, Long categoryId, String categoryName, QuestionType type,
                              String content, List<OptionVO> options, Integer difficulty,
                              String answer, String referenceAnswer, String analysis,
                              Integer status, LocalDateTime createdAt, LocalDateTime updatedAt) {
}
