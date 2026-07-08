package com.example.learning.assistant.dto;

import java.time.LocalDateTime;

/**
 * AI 助教会话列表项。
 */
public record QaSessionVO(Long id, String title, LocalDateTime createdAt, LocalDateTime updatedAt) {
}
