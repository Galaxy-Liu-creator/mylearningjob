package com.example.learning.study.dto;

import com.example.learning.question.entity.QuestionType;

import java.time.LocalDateTime;

/**
 * 契约 4.3 收藏列表项
 */
public record FavoriteItemVO(Long id, Long questionId, QuestionType type, String content,
                             String categoryName, Integer difficulty, LocalDateTime createdAt) {
}
