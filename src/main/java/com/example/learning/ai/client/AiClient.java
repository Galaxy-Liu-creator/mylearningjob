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
import java.util.Map;
import java.util.concurrent.TimeoutException;

/** River OpenAI Chat 客户端，供助手、题目解析和资料 JSON 抽取共用。 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AiClient {

    private final WebClient aiWebClient;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;

    /** 统一使用 SSE，再聚合为完整文本，避免长文档的非流式网关超时。 */
    public String chatCompletion(String systemPrompt, String userPrompt, boolean jsonMode) {
        return streamDeltas(buildRequest(systemPrompt, userPrompt, jsonMode))
                .collectList()
                .map(parts -> String.join("", parts))
                .block();
    }

    public Flux<String> chatCompletionStream(String systemPrompt, String userPrompt) {
        return chatCompletionStream(systemPrompt, (Object) userPrompt);
    }

    /** userContent 为纯文本或 ChatCompletionRequest 的 text / image_url 内容块列表。 */
    public Flux<String> chatCompletionStream(String systemPrompt, Object userContent) {
        return streamDeltas(buildRequest(systemPrompt, userContent, false));
    }

    private ChatCompletionRequest buildRequest(String systemPrompt, Object userContent, boolean jsonMode) {
        return new ChatCompletionRequest(aiProperties.getModel(), List.of(
                new ChatCompletionRequest.Message("system", systemPrompt),
                new ChatCompletionRequest.Message("user", userContent)),
                16384, 1.0, true, "none", jsonMode ? Map.of("type", "json_object") : null);
    }

    /** 每次订阅独立记录结束帧；提前断流、空回答和截断都显式失败。 */
    private Flux<String> streamDeltas(ChatCompletionRequest request) {
        return Flux.defer(() -> {
            if (aiProperties.getApiKey() == null || aiProperties.getApiKey().isBlank()) {
                return Flux.error(new IllegalStateException("请在本地 .env 或环境变量中填写 AI_API_KEY 后重启后端"));
            }
            boolean[] done = {false};
            boolean[] hasContent = {false};
            Flux<String> deltas = aiWebClient.post()
                    .uri("/chat/completions")
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .bodyValue(request)
                    .retrieve()
                    .bodyToFlux(String.class)
                    .timeout(Duration.ofMillis(aiProperties.getTimeout()))
                    // [DONE] 后主动取消上游，即使网关保持连接也能及时结束。
                    .takeUntil(data -> "[DONE]".equals(data.trim()))
                    .<String>handle((data, sink) -> {
                        if (data.isBlank()) return;
                        if ("[DONE]".equals(data.trim())) {
                            done[0] = true;
                            return;
                        }
                        String text = extractDelta(data);
                        if (text != null && !text.isEmpty()) {
                            hasContent[0] |= !text.isBlank();
                            sink.next(text);
                        }
                    });
            return deltas.concatWith(Flux.defer(() -> {
                if (!done[0]) return Flux.error(new IllegalStateException("AI响应提前断开，缺少 [DONE] 结束帧"));
                if (!hasContent[0]) return Flux.error(new IllegalStateException("AI API返回空响应"));
                return Flux.empty();
            }));
        }).onErrorMap(error -> {
            // 上游错误正文可能含请求数据；日志和前端只传递状态与本地错误说明。
            if (error instanceof WebClientResponseException http) {
                log.warn("AI服务返回 HTTP {}", http.getStatusCode().value());
                return new IllegalStateException("AI服务调用失败: HTTP " + http.getStatusCode().value());
            }
            if (error instanceof TimeoutException) return new IllegalStateException("AI服务响应超时");
            if (error instanceof IllegalStateException) return error;
            log.warn("AI服务连接失败: {}", error.getClass().getSimpleName());
            return new IllegalStateException("AI服务连接失败，请检查 AI_BASE_URL 和网络连接");
        });
    }

    /** 仅输出回答 content；reasoning_content、角色帧与 usage 帧不作为答案。 */
    String extractDelta(String data) {
        final JsonNode node;
        try {
            node = objectMapper.readTree(data);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI返回了无效的 SSE JSON 数据");
        }
        if (node == null || !node.isObject()) throw new IllegalStateException("AI返回了无效的响应结构");
        if (node.has("error")) throw new IllegalStateException("AI服务返回错误事件，请检查账户、模型和配额");
        JsonNode choices = node.path("choices");
        if (!choices.isArray()) throw new IllegalStateException("AI响应缺少 choices 数组");
        if (choices.isEmpty()) {
            if (node.has("usage")) return null;
            throw new IllegalStateException("AI响应的 choices 为空");
        }
        JsonNode choice = choices.get(0);
        JsonNode reason = choice.path("finish_reason");
        if (!reason.isMissingNode() && !reason.isNull() && !"stop".equals(reason.asText())) {
            if ("length".equals(reason.asText())) throw new IllegalStateException("AI输出达到 token 上限，回答被截断");
            throw new IllegalStateException("AI回答未正常完成，请检查模型输出限制");
        }
        JsonNode delta = choice.path("delta");
        if (!delta.isObject()) throw new IllegalStateException("AI响应缺少 delta 对象");
        JsonNode content = delta.path("content");
        if (content.isMissingNode() || content.isNull()) return null;
        if (!content.isTextual()) throw new IllegalStateException("AI响应 content 类型错误");
        return content.asText();
    }

    /**
     * 调用并解析为JSON对象
     */
    public <T> T chatCompletionWithJson(String systemPrompt, String userPrompt, Class<T> resultClass) {
        String jsonContent = stripJsonWrapper(chatCompletion(systemPrompt, userPrompt, true));
        try {
            return objectMapper.readValue(jsonContent, resultClass);
        } catch (JsonProcessingException e) {
            log.error("解析AI返回的JSON失败");
            throw new RuntimeException("AI返回的JSON格式错误");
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
