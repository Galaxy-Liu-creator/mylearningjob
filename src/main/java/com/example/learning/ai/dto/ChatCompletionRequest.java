package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * OpenAI兼容的Chat Completion请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ChatCompletionRequest {

    private String model;

    private List<Message> messages;

    private Double temperature;

    /** 旧字段，保留兼容；gpt-5 系列改用 max_completion_tokens。不赋值即不发送。 */
    @JsonProperty("max_tokens")
    private Integer maxTokens;

    /** gpt-5 系列要求用 max_completion_tokens 限制输出 token */
    @JsonProperty("max_completion_tokens")
    private Integer maxCompletionTokens;

    /** 流式输出（SSE）。中转站网关对非流式长请求会 504，统一走流式 */
    private Boolean stream;

    @JsonProperty("response_format")
    private ResponseFormat responseFormat;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Message {
        private String role; // system, user, assistant
        private String content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ResponseFormat {
        private String type; // json_object
    }
}
