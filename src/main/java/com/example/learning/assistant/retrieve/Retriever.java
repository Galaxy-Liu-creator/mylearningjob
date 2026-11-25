package com.example.learning.assistant.retrieve;

import java.util.List;

/**
 * 语料检索器抽象：当前实现为 MySQL ngram 全文检索（FulltextRetriever）；
 * 中转站支持 embeddings 后可新增向量实现替换（接口不变）。
 */
public interface Retriever {

    /**
     * 在指定学科的语料中检索与 query 最相关的片段。
     *
     * @param subjectId 学科隔离
     * @param query     检索关键词（通常经 LLM 查询改写）
     * @param topK      返回片段数上限
     */
    List<Snippet> retrieve(Long subjectId, String query, int topK);

    /**
     * 在显式指定的讲义/题库范围内检索片段；当 {@code scope} 为空或未限定范围时退回全学科默认检索。
     */
    default List<Snippet> retrieve(Long subjectId, String query, int topK, RetrievalScope scope) {
        return retrieve(subjectId, query, topK);
    }
}
