package com.example.learning.review.dto;

import com.example.learning.question.dto.QuestionDetailVO;

/**
 * 今日复习队列项：复习卡片 id + 题目详情（practice 模式，不含答案）。
 */
public record ReviewCardVO(Long cardId, QuestionDetailVO question) {
}
