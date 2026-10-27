package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 旧请求类型，仅保留源码兼容。运行时请求统一使用 {@link ChatCompletionRequest}。
 * 保留此文件也使当前 Comet 版本能为工作区生成完整的候选摘要。
 */
@Deprecated(since = "2026-10-26", forRemoval = true)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AnthropicMessageRequest {
    private String model;
    private String system;
    private List<Message> messages;
    @JsonProperty("max_tokens")
    private Integer maxTokens;
    private Double temperature;
    private Boolean stream;
    private Thinking thinking;

    public record Thinking(String type) {
        public static Thinking disabled() { return new Thinking("disabled"); }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Message {
        private String role;
        private Object content;
    }

    public record TextBlock(String type, String text) {
        public static TextBlock of(String text) { return new TextBlock("text", text); }
    }

    public record ImageBlock(String type, Source source) {
        public record Source(String type, @JsonProperty("media_type") String mediaType, String data) {}
        public static ImageBlock base64(String mediaType, String data) {
            return new ImageBlock("image", new Source("base64", mediaType, data));
        }
    }
}
