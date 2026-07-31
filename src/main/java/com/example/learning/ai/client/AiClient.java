package com.example.learning.ai.client;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.AnthropicMessageRequest;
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
 * 中转站（anyrouter.top）为 Anthropic 原生端点，走 /v1/messages（非 OpenAI /v1/chat/completions）。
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
     * @param jsonMode     是否期望JSON输出（Anthropic 无 response_format，仅靠提示词约束，此参数保留兼容）
     * @return AI返回的内容
     */
    public String chatCompletion(String systemPrompt, String userPrompt, boolean jsonMode) {
        AnthropicMessageRequest request = buildRequest(systemPrompt, userPrompt);

        log.debug("调用AI API(stream), model={}, jsonMode={}", aiProperties.getModel(), jsonMode);

        try {
            StringBuilder content = new StringBuilder();

            streamDeltas(request)
                    .doOnNext(content::append)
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
        return chatCompletionStream(systemPrompt, (Object) userPrompt);
    }

    /**
     * 流式调用（多模态）：userContent 为 String（纯文本）或 content block 列表
     * （{@link AnthropicMessageRequest.TextBlock} / {@link AnthropicMessageRequest.ImageBlock}）。
     */
    public Flux<String> chatCompletionStream(String systemPrompt, Object userContent) {
        AnthropicMessageRequest request = buildRequest(systemPrompt, userContent);
        log.debug("调用AI API(stream-passthrough), model={}", aiProperties.getModel());
        return streamDeltas(request)
                .onErrorMap(e -> {
                    log.error("AI流式调用失败", e);
                    return new RuntimeException("AI服务调用失败: " + e.getMessage(), e);
                });
    }

    /** 发起流式请求并解析为增量文本流；message_stop 帧后主动完结，不依赖网关断开连接 */
    private Flux<String> streamDeltas(AnthropicMessageRequest request) {
        return aiWebClient.post()
                .uri("/v1/messages")
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(request)
                .retrieve()
                .bodyToFlux(String.class)
                .timeout(Duration.ofMillis(aiProperties.getTimeout()))
                // 部分网关发送 message_stop 后仍挂住连接，导致流迟迟不 complete、
                // 下游 SSE 不结束（前端表现为回答完还在"等待输入"）：这里主动完结
                .takeUntil(this::isMessageStop)
                .filter(data -> data != null && !data.isBlank() && !"[DONE]".equals(data.trim()))
                .mapNotNull(this::extractDelta)
                .filter(s -> !s.isEmpty());
    }

    /** 统一构造 Anthropic Messages 请求体（userContent：String 或 content block 列表） */
    private AnthropicMessageRequest buildRequest(String systemPrompt, Object userContent) {
        return AnthropicMessageRequest.builder()
                .model(aiProperties.getModel())
                // system 是顶层字段，不能塞进 messages（Anthropic 只接受 user/assistant 角色）
                .system(systemPrompt)
                .messages(List.of(
                        AnthropicMessageRequest.Message.builder()
                                .role("user")
                                .content(userContent)
                                .build()
                ))
                // Anthropic 必填；JSON 抽取输出可能很长，给足空间避免截断
                .maxTokens(16384)
                .temperature(1.0)
                .stream(true)
                // 关闭思维链：Kimi/DeepSeek 兼容端点默认开启，思考会拖慢响应并挤占输出预算
                .thinking(AnthropicMessageRequest.Thinking.disabled())
                .build();
    }

    /** 是否为 Anthropic 流结束帧（message_stop） */
    boolean isMessageStop(String data) {
        if (data == null || !data.contains("message_stop")) {
            return false;
        }
        try {
            return "message_stop".equals(objectMapper.readTree(data).path("type").asText(""));
        } catch (JsonProcessingException e) {
            return false;
        }
    }

    /**
     * 解析单个SSE chunk，提取增量文本。
     * 主解析 Anthropic 流式格式（content_block_delta -> delta.text）；
     * 兼容个别网关下发的 OpenAI 格式（choices[0].delta.content / message.content）。
     *
     * @return 增量文本；控制帧（message_start / ping / usage 等）或无法解析时返回 null
     */
    String extractDelta(String data) {
        try {
            JsonNode node = objectMapper.readTree(data);

            // Anthropic：仅 content_block_delta 携带文本增量，其余事件（message_start、
            // content_block_start/stop、message_delta/stop、ping）忽略
            String type = node.path("type").asText("");
            if ("content_block_delta".equals(type)) {
                JsonNode text = node.path("delta").path("text");
                return text.isTextual() ? text.asText() : null;
            }
            if (type.startsWith("message_") || type.startsWith("content_block_")
                    || "ping".equals(type)) {
                return null; // Anthropic 控制帧
            }

            // 兼容 OpenAI 流式格式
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
