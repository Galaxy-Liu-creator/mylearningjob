package com.example.learning.questionset.dto;

import com.example.learning.question.entity.QuestionType;

/** 已发布套题中某题型可参与随机练习的启用题数量。 */
public record QuestionTypeCountVO(QuestionType type, long count) {
}
