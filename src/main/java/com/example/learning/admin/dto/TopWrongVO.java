package com.example.learning.admin.dto;

import com.example.learning.question.entity.QuestionType;

/**
 * 契约 5.3.3：{ questionId, content(截断), type, categoryName, wrongCount, wrongRate(0-100) }
 */
public record TopWrongVO(Long questionId, String content, QuestionType type,
                         String categoryName, long wrongCount, double wrongRate) {
}
