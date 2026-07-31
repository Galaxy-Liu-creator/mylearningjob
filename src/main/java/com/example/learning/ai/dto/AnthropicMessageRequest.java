package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Anthropic Messages API 请求体。
 * <p>
 * 中转站（anyrouter.top）仅提供 Anthropic 原生端点 /v1/messages，不支持 OpenAI 的
 * /v1/chat/completions。与 OpenAI 格式的差异：
 * <ul>
 *   <li>system 提示词是<b>顶层字段</b>，不能作为 role=system 的 message（否则 400）</li>
 *   <li>限制输出用 max_tokens（Anthropic 必填），无 max_completion_tokens</li>
 *   <li>无 response_format：JSON 输出靠提示词约束 + 客户端剥离代码围栏</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AnthropicMessageRequest {

    private String model;

    /** 系统提示词（顶层字段，非 message） */
    private String system;

    private List<Message> messages;

    /** Anthropic 必填：最大输出 token 数 */
    @JsonProperty("max_tokens")
    private Integer maxTokens;

    private Double temperature;

    /** 流式输出（SSE）。中转站网关对非流式长请求会超时，统一走流式 */
    private Boolean stream;

    /**
     * 思考模式开关。Kimi/DeepSeek 等 Anthropic 兼容端点默认开启思维链，
     * 思考内容按输出计费且会耗尽 max_tokens 导致 JSON 截断，故显式关闭；
     * Anthropic 官方端点同样接受 {"type":"disabled"}（即其默认值），可安全携带。
     */
    private Thinking thinking;

    /** 思考模式：{"type":"enabled"} / {"type":"disabled"} */
    public record Thinking(String type) {
        public static Thinking disabled() {
            return new Thinking("disabled");
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Message {
        /** Anthropic 仅允许 user / assistant */
        private String role;
        /** 纯文本时为 String；多模态（图片+文本）时为 content block 列表 */
        private Object content;
    }

    /** 文本 content block：{"type":"text","text":"..."} */
    public record TextBlock(String type, String text) {
        public static TextBlock of(String text) {
            return new TextBlock("text", text);
        }
    }

    /** 图片 content block：{"type":"image","source":{"type":"base64","media_type":"...","data":"..."}} */
    public record ImageBlock(String type, Source source) {
        public record Source(String type, @JsonProperty("media_type") String mediaType, String data) {
        }

        public static ImageBlock base64(String mediaType, String base64Data) {
            return new ImageBlock("image", new Source("base64", mediaType, base64Data));
        }
    }
}
