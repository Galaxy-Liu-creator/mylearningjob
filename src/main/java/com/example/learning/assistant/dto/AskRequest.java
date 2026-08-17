package com.example.learning.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * AI 助教提问请求：question 必填，sessionId 为空表示开启新会话（后端自动创建并以 SSE session 事件回传），
 * history 为最近几轮问答（前端最多传 3 轮），
 * attachments 为随问题上传的附件（先经 /api/assistant/attachments 上传取得 url）。
 */
public record AskRequest(
        @NotBlank(message = "问题不能为空")
        @Size(max = 1000, message = "问题过长")
        String question,
        Long sessionId,
        List<HistoryItem> history,
        @Size(max = 5, message = "附件最多 5 个")
        List<AttachmentRef> attachments
) {
    public record HistoryItem(String q, String a) {
    }

    /** 新客户端传服务端文件 id；url 仅用于旧客户端兼容。 */
    public record AttachmentRef(Long id, String url, String name) {
        public AttachmentRef(String url, String name) {
            this(null, url, name);
        }
    }
}
