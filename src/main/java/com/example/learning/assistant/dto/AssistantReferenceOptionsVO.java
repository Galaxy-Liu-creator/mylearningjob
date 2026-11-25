package com.example.learning.assistant.dto;

import java.util.List;

/**
 * 学科 AI 助教可供「@」引用的资料清单：当前学科下已发布的讲义与题库，按章节序排列。
 */
public record AssistantReferenceOptionsVO(
        List<ResourceItem> resources,
        List<QuestionSetItem> questionSets
) {
    public record ResourceItem(Long id, String title, long blockCount) {
    }

    public record QuestionSetItem(Long id, String title, long questionCount) {
    }
}
