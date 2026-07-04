package com.example.learning.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * AI 助教提问请求：question 必填，history 为最近几轮问答（前端最多传 3 轮）。
 */
public record AskRequest(
        @NotBlank(message = "问题不能为空")
        @Size(max = 1000, message = "问题过长")
        String question,
        List<HistoryItem> history
) {
    public record HistoryItem(String q, String a) {
    }
}
