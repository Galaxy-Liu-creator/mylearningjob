package com.example.learning.assistant.dto;

import com.example.learning.assistant.retrieve.Snippet;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 助教会话内单条历史问答（来自 rag_qa_log，按时间正序返回）。
 */
public record QaHistoryItemVO(Long id, String question, String answer,
                              List<Snippet> sources, LocalDateTime createdAt, String modelLabel) {
    public QaHistoryItemVO(Long id, String question, String answer,
                           List<Snippet> sources, LocalDateTime createdAt) {
        this(id, question, answer, sources, createdAt, null);
    }
}
