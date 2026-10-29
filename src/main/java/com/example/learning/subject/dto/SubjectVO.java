package com.example.learning.subject.dto;

import java.time.LocalDateTime;

/**
 * 学科VO
 */
public record SubjectVO(
        Long id,
        String name,
        String description,
        String coverUrl,
        Integer sort,
        Integer status,
        Long questionCount,
        Long questionSetCount,
        Long resourceCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
