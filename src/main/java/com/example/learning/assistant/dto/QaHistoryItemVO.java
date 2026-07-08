package com.example.learning.assistant.dto;

import com.example.learning.assistant.retrieve.Snippet;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 助教历史对话项（来自 rag_qa_log），id 兼作「加载更早」的游标。
 */
public record QaHistoryItemVO(Long id, String question, String answer,
                              List<Snippet> sources, LocalDateTime createdAt) {
}
