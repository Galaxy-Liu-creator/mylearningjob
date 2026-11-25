package com.example.learning.assistant.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * AI 助教提问请求：question 必填，sessionId 为空表示开启新会话（后端自动创建并以 SSE session 事件回传），
 * history 字段仅为旧客户端请求体兼容保留，服务端已统一从当前用户+学科的持久化会话日志读取最近 3 轮对话，不再信任前端透传，
 * attachments 为随问题上传的附件（先经 /api/assistant/attachments 上传取得 id/url），
 * references 为用户通过「@」显式指定的讲义/题库范围（为空表示默认引用当前学科全部资料）。
 */
public record AskRequest(
        @NotBlank(message = "问题不能为空")
        @Size(max = 1000, message = "问题过长")
        String question,
        Long sessionId,
        List<HistoryItem> history,
        @Size(max = 5, message = "附件最多 5 个")
        List<AttachmentRef> attachments,
        Long providerId,
        @Size(max = 120, message = "模型名称过长")
        String model,
        @Size(max = 16, message = "思考强度参数过长")
        String reasoningEffort,
        @Valid
        @Size(max = 10, message = "单次最多引用 10 项资料")
        List<ContextRef> references
) {
    public AskRequest(String question, Long sessionId, List<HistoryItem> history, List<AttachmentRef> attachments) {
        this(question, sessionId, history, attachments, null, null, null, null);
    }

    public AskRequest(String question, Long sessionId, List<HistoryItem> history, List<AttachmentRef> attachments,
                      Long providerId, String model, String reasoningEffort) {
        this(question, sessionId, history, attachments, providerId, model, reasoningEffort, null);
    }

    public record HistoryItem(String q, String a) {
    }

    /** 新客户端传服务端文件 id；url 仅用于旧客户端兼容。 */
    public record AttachmentRef(Long id, String url, String name) {
        public AttachmentRef(String url, String name) {
            this(null, url, name);
        }
    }

    /** 用户通过「@」显式引用的单份讲义（RESOURCE）或题库套题（QUESTION_SET）。 */
    public record ContextRef(
            @NotNull(message = "引用类型不能为空")
            ReferenceType type,
            @NotNull(message = "引用目标不能为空")
            Long id
    ) {
        public enum ReferenceType {
            RESOURCE,
            QUESTION_SET
        }
    }
}
