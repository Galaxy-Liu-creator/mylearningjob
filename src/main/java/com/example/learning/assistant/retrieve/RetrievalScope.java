package com.example.learning.assistant.retrieve;

import java.util.List;

/**
 * AI 助教检索范围：为空表示默认检索当前学科全部已发布语料；
 * 非空表示用户通过「@」显式指定了讲义（resourceIds）和/或题库（questionSetTaskIds）。
 *
 * @param resourceIds         显式引用的已发布学习资源 ID（保序、去重）
 * @param questionSetTaskIds  显式引用的已发布题库任务 ID（保序、去重）
 * @param preferBroadCoverage 问题属于总览/总结/出题类宽泛提问时，为指定资料补充有序覆盖片段
 */
public record RetrievalScope(
        List<Long> resourceIds,
        List<Long> questionSetTaskIds,
        boolean preferBroadCoverage
) {
    public RetrievalScope {
        resourceIds = resourceIds == null ? List.of() : List.copyOf(resourceIds);
        questionSetTaskIds = questionSetTaskIds == null ? List.of() : List.copyOf(questionSetTaskIds);
    }

    public RetrievalScope(List<Long> resourceIds, List<Long> questionSetTaskIds) {
        this(resourceIds, questionSetTaskIds, false);
    }

    public static RetrievalScope all() {
        return new RetrievalScope(List.of(), List.of(), false);
    }

    public boolean isScoped() {
        return !resourceIds.isEmpty() || !questionSetTaskIds.isEmpty();
    }

    public boolean hasResources() {
        return !resourceIds.isEmpty();
    }

    public boolean hasQuestionSets() {
        return !questionSetTaskIds.isEmpty();
    }
}
