package com.example.learning.questionset.dto;

import java.time.LocalDateTime;

/** 学习者侧套题卡片 */
public record QuestionSetVO(Long taskId, String name, long questionCount, LocalDateTime createdAt) {
}
