package com.example.learning.ai.client;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.ChatCompletionRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;

/**
 * AI客户端，封装中转站API调用。
 * 统一使用流式（SSE）请求：中转站网关对非流式长请求约 60s 即返回 504，
 * 流式连接持续有数据传输，可支撑长文档抽取这类分钟级生成任务。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AiClient {

    private final WebClient aiWebClient;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;

    /**
     * 调用Chat Completion接口（流式聚合为完整文本）
     *
     * @param systemPrompt 系统提示词
     * @param userPrompt   用户提示词
     * @param jsonMode     是否启用JSON模式
     * @return AI返回的内容
     */
    public String chatCompletion(String systemPrompt, String userPrompt, boolean jsonMode) {
        ChatCompletionRequest request = buildRequest(systemPrompt, userPrompt, jsonMode);

        log.debug("调用AI API(stream), model={}, jsonMode={}", aiProperties.getModel(), jsonMode);

        try {
            StringBuilder content = new StringBuilder();

            aiWebClient.post()
                    .uri("/v1/chat/completions")
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .bodyValue(request)
                    .retrieve()
                    .bodyToFlux(String.class)
                    .timeout(Duration.ofMillis(aiProperties.getTimeout()))
                    .filter(data -> data != null && !data.isBlank() && !"[DONE]".equals(data.trim()))
                    .doOnNext(data -> {
                        String delta = extractDelta(data);
                        if (delta != null) {
                            content.append(delta);
                        }
                    })
                    .blockLast();

            if (content.isEmpty()) {
                throw new RuntimeException("AI API返回空响应");
            }

            log.debug("AI返回内容长度: {}", content.length());
            return content.toString();
        } catch (WebClientResponseException e) {
            // 中转站错误（如 403 客户端限制、余额不足）会把原因放在响应体里，单独记录便于排查
            log.error("调用AI API失败: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString(), e);
            throw new RuntimeException("AI服务调用失败: " + e.getStatusCode() + " " + e.getResponseBodyAsString(), e);
        } catch (Exception e) {
            log.error("调用AI API失败", e);
            throw new RuntimeException("AI服务调用失败: " + e.getMessage(), e);
        }
    }

    /**
     * 流式调用：逐 delta 发射内容片段（不聚合），供 SSE 透传给前端。
     * 错误统一转 RuntimeException，由调用方决定如何呈现。
     */
    public Flux<String> chatCompletionStream(String systemPrompt, String userPrompt) {
        ChatCompletionRequest request = buildRequest(systemPrompt, userPrompt, false);
        log.debug("调用AI API(stream-passthrough), model={}", aiProperties.getModel());
        return aiWebClient.post()
                .uri("/v1/chat/completions")
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(request)
                .retrieve()
                .bodyToFlux(String.class)
                .timeout(Duration.ofMillis(aiProperties.getTimeout()))
                .filter(data -> data != null && !data.isBlank() && !"[DONE]".equals(data.trim()))
                .mapNotNull(this::extractDelta)
                .filter(s -> !s.isEmpty())
                .onErrorMap(e -> {
                    log.error("AI流式调用失败", e);
                    return new RuntimeException("AI服务调用失败: " + e.getMessage(), e);
                });
    }

    /** 统一构造 Chat Completion 请求体（gpt-5 系参数适配集中在此） */
    private ChatCompletionRequest buildRequest(String systemPrompt, String userPrompt, boolean jsonMode) {
        ChatCompletionRequest.ChatCompletionRequestBuilder requestBuilder = ChatCompletionRequest.builder()
                .model(aiProperties.getModel())
                // gpt-5 系列仅支持默认 temperature=1
                .temperature(1.0)
                // gpt-5 系列用 max_completion_tokens；JSON 输出可能很长，给足空间避免截断
                .maxCompletionTokens(16384)
                .stream(true)
                .messages(List.of(
                        ChatCompletionRequest.Message.builder()
                                .role("system")
                                .content(systemPrompt)
                                .build(),
                        ChatCompletionRequest.Message.builder()
                                .role("user")
                                .content(userPrompt)
                                .build()
                ));

        if (jsonMode) {
            requestBuilder.responseFormat(ChatCompletionRequest.ResponseFormat.builder()
                    .type("json_object")
                    .build());
        }
        return requestBuilder.build();
    }

    /**
     * 解析单个SSE chunk，提取增量文本。
     * 兼容 OpenAI 流式格式（choices[0].delta.content）与个别网关
     * 直接下发完整 message 的情况（choices[0].message.content）。
     *
     * @return 增量文本；控制帧（usage 等）或无法解析时返回 null
     */
    String extractDelta(String data) {
        try {
            JsonNode node = objectMapper.readTree(data);
            JsonNode choices = node.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return null; // usage 等控制帧，忽略
            }
            JsonNode first = choices.get(0);
            JsonNode delta = first.path("delta").path("content");
            if (delta.isTextual()) {
                return delta.asText();
            }
            JsonNode message = first.path("message").path("content");
            if (message.isTextual()) {
                return message.asText();
            }
            return null;
        } catch (JsonProcessingException e) {
            log.warn("跳过无法解析的SSE数据块: {}", data);
            return null;
        }
    }

    /**
     * 调用并解析为JSON对象
     */
    public <T> T chatCompletionWithJson(String systemPrompt, String userPrompt, Class<T> resultClass) {
        String jsonContent = stripJsonWrapper(chatCompletion(systemPrompt, userPrompt, true));
        try {
            return objectMapper.readValue(jsonContent, resultClass);
        } catch (JsonProcessingException e) {
            log.error("解析AI返回的JSON失败: {}", jsonContent, e);
            throw new RuntimeException("AI返回的JSON格式错误", e);
        }
    }

    /**
     * 剥离模型返回中的 Markdown 代码围栏与 JSON 前后的多余文字。
     * 部分后端（如 Anthropic 系模型经 OpenAI 兼容层）会忽略 response_format，
     * 把 JSON 包在 ```json ... ``` 中返回。
     */
    private String stripJsonWrapper(String content) {
        if (content == null) {
            return null;
        }
        String text = content.trim();
        if (text.startsWith("```")) {
            int firstLineEnd = text.indexOf('\n');
            if (firstLineEnd > 0) {
                text = text.substring(firstLineEnd + 1);
            }
            int closingFence = text.lastIndexOf("```");
            if (closingFence >= 0) {
                text = text.substring(0, closingFence);
            }
            text = text.trim();
        }
        // 兜底：截取首个 '{' 到最后一个 '}' 之间的内容
        if (!text.startsWith("{")) {
            int start = text.indexOf('{');
            int end = text.lastIndexOf('}');
            if (start >= 0 && end > start) {
                text = text.substring(start, end + 1);
            }
        }
        return text;
    }
}
