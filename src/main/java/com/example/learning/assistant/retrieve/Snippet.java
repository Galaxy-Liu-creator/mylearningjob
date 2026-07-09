package com.example.learning.assistant.retrieve;

/**
 * 检索片段：RAG 问答的引用来源单元。
 *
 * @param sourceType BLOCK（资源知识板块）/ CHUNK（导入文档切片）/ QUESTION（题库题目）
 * @param sourceId   片段自身 id
 * @param resourceId 归属学习资源 id（BLOCK 有值，CHUNK/QUESTION 为 null）
 * @param title      展示标题（BLOCK=板块标题；CHUNK=来源文件名；QUESTION=题干前缀）
 * @param text       片段正文（喂给 LLM 的上下文）
 * @param score      全文检索相关度得分
 */
public record Snippet(
        String sourceType,
        Long sourceId,
        Long resourceId,
        String title,
        String text,
        double score
) {
}
