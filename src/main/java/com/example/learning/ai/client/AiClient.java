package com.example.learning.ai.client;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.dto.AiProtocol;
import com.example.learning.ai.dto.ChatCompletionRequest;
import com.example.learning.ai.dto.ReasoningEffort;
import com.example.learning.ai.security.AiUrlValidator;
import com.example.learning.common.exception.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 统一 AI 客户端：
 * - 系统批量抽取继续使用配置的 OpenAI Chat 端点；
 * - 学科 AI 助教与做题 AI 解析使用个人 {@link AiCallTarget}（支持 OpenAI 兼容与 Anthropic 协议及思考强度）。
 */
@Component
@Slf4j
public class AiClient {

    public static final String ANTHROPIC_VERSION = "2023-06-01";
    private static final int TEST_CONNECTION_TIMEOUT_MS = 20_000;

    private final WebClient aiWebClient;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;
    private final AiUrlValidator urlValidator;

    @Autowired
    public AiClient(WebClient aiWebClient, AiProperties aiProperties, ObjectMapper objectMapper) {
        this.aiWebClient = aiWebClient;
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
        this.urlValidator = new AiUrlValidator(aiProperties);
    }

    public record ImageInput(String mediaType, String base64) {
    }

    /** 流式输出片段：区分模型内部推理思考（REASONING）与正式回答正文（CONTENT）。 */
    public record StreamChunk(Kind kind, String text) {
        public enum Kind {
            REASONING,
            CONTENT
        }

        public static StreamChunk reasoning(String text) {
            return new StreamChunk(Kind.REASONING, text);
        }

        public static StreamChunk content(String text) {
            return new StreamChunk(Kind.CONTENT, text);
        }
    }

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

    /** 按用户个人配置执行非流式聚合问答（如助教检索词改写）。 */
    public String chatCompletion(AiCallTarget target, String systemPrompt, String userPrompt) {
        return chatCompletionStream(target, systemPrompt, List.of(), userPrompt)
                .collectList()
                .map(parts -> String.join("", parts))
                .block();
    }

    /** 按用户个人配置流式问答（纯文本）。 */
    public Flux<String> chatCompletionStream(AiCallTarget target, String systemPrompt, String userPrompt) {
        return chatCompletionStream(target, systemPrompt, List.of(), userPrompt);
    }

    /** 按用户个人配置流式问答（支持图片多模态，自动适配 OpenAI / Anthropic 格式）。 */
    public Flux<String> chatCompletionStream(AiCallTarget target,
                                             String systemPrompt,
                                             List<ImageInput> images,
                                             String userPrompt) {
        return streamTarget(target, systemPrompt, images == null ? List.of() : images, userPrompt, false);
    }

    /**
     * 按用户个人配置流式问答，并保留模型的实时思考过程（OpenAI reasoning_content/reasoning、Anthropic thinking_delta）
     * 与正式回答正文（content/text_delta），供 AI 助教向用户实时呈现思考进度。
     */
    public Flux<StreamChunk> chatCompletionStreamDetailed(AiCallTarget target,
                                                          String systemPrompt,
                                                          List<ImageInput> images,
                                                          String userPrompt) {
        return streamTargetDetailed(target, systemPrompt, images == null ? List.of() : images, userPrompt);
    }

    /** 发送最小探活请求校验个人端点、协议、密钥与模型可用性，返回往返耗时（毫秒）。 */
    public long testConnection(AiCallTarget target) {
        long startNs = System.nanoTime();
        streamTarget(target, "You are a connectivity probe.", List.of(), "Reply OK.", true)
                .collectList()
                .block(Duration.ofMillis(TEST_CONNECTION_TIMEOUT_MS + 1000L));
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        return Math.max(1L, elapsedMs);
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
            String globalKey = aiProperties.getApiKey().trim();
            return consumeSse(
                    aiWebClient.post()
                            .uri("/chat/completions")
                            .headers(headers -> {
                                headers.set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
                                headers.set(HttpHeaders.USER_AGENT, aiProperties.getUserAgent());
                                headers.setBearerAuth(globalKey);
                            })
                            .accept(MediaType.TEXT_EVENT_STREAM)
                            .bodyValue(request)
                            .retrieve()
                            .bodyToFlux(String.class),
                    aiProperties.getTimeout(),
                    data -> "[DONE]".equals(data.trim()),
                    this::extractDelta,
                    false);
        });
    }

    private Flux<String> streamTarget(AiCallTarget target,
                                      String systemPrompt,
                                      List<ImageInput> images,
                                      String userPrompt,
                                      boolean pingMode) {
        return Flux.defer(() -> {
            if (target == null || target.apiKey() == null || target.apiKey().isBlank()) {
                return Flux.error(new IllegalStateException("请先配置并启用个人 API 密钥"));
            }
            String endpoint = urlValidator.validateAndResolveEndpoint(target.baseUrl(), target.protocol());
            URI endpointUri = URI.create(endpoint);
            int timeoutMs = pingMode ? TEST_CONNECTION_TIMEOUT_MS : aiProperties.getTimeout();

            Object payload = target.protocol() == AiProtocol.ANTHROPIC
                    ? buildAnthropicPayload(target, systemPrompt, images, userPrompt, pingMode)
                    : buildOpenAiPayload(target, systemPrompt, images, userPrompt, pingMode);

            Predicate<String> isStopFrame = target.protocol() == AiProtocol.ANTHROPIC
                    ? this::isAnthropicStopFrame
                    : data -> "[DONE]".equals(data.trim());

            Function<String, String> extractor = target.protocol() == AiProtocol.ANTHROPIC
                    ? this::extractAnthropicDelta
                    : this::extractDelta;

            WebClient.RequestHeadersSpec<?> spec = aiWebClient.post()
                    .uri(endpointUri)
                    .headers(headers -> applyTargetAuthHeaders(headers, target))
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .bodyValue(payload);

            return consumeSse(spec.retrieve().bodyToFlux(String.class), timeoutMs, isStopFrame, extractor, true);
        });
    }

    private Flux<StreamChunk> streamTargetDetailed(AiCallTarget target,
                                                   String systemPrompt,
                                                   List<ImageInput> images,
                                                   String userPrompt) {
        return Flux.defer(() -> {
            if (target == null || target.apiKey() == null || target.apiKey().isBlank()) {
                return Flux.error(new IllegalStateException("请先配置并启用个人 API 密钥"));
            }
            String endpoint = urlValidator.validateAndResolveEndpoint(target.baseUrl(), target.protocol());
            URI endpointUri = URI.create(endpoint);
            int timeoutMs = aiProperties.getTimeout();

            Object payload = target.protocol() == AiProtocol.ANTHROPIC
                    ? buildAnthropicPayload(target, systemPrompt, images, userPrompt, false)
                    : buildOpenAiPayload(target, systemPrompt, images, userPrompt, false);

            Predicate<String> isStopFrame = target.protocol() == AiProtocol.ANTHROPIC
                    ? this::isAnthropicStopFrame
                    : data -> "[DONE]".equals(data.trim());

            Function<String, List<StreamChunk>> extractor = target.protocol() == AiProtocol.ANTHROPIC
                    ? this::extractAnthropicChunks
                    : this::extractOpenAiChunks;

            WebClient.RequestHeadersSpec<?> spec = aiWebClient.post()
                    .uri(endpointUri)
                    .headers(headers -> applyTargetAuthHeaders(headers, target))
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .bodyValue(payload);

            return consumeSseChunks(spec.retrieve().bodyToFlux(String.class), timeoutMs, isStopFrame, extractor, true);
        });
    }

    private Flux<StreamChunk> consumeSseChunks(Flux<String> rawStream,
                                               int timeoutMs,
                                               Predicate<String> isStopFrame,
                                               Function<String, List<StreamChunk>> chunkExtractor,
                                               boolean userTarget) {
        return Flux.defer(() -> {
            boolean[] done = {false};
            boolean[] hasContent = {false};
            Flux<StreamChunk> chunks = rawStream
                    .timeout(Duration.ofMillis(timeoutMs))
                    .takeUntil(data -> data != null && isStopFrame.test(data))
                    .concatMapIterable(data -> {
                        if (data == null || data.isBlank()) return List.of();
                        if (isStopFrame.test(data)) {
                            done[0] = true;
                            return List.of();
                        }
                        List<StreamChunk> extracted = chunkExtractor.apply(data);
                        if (extracted == null || extracted.isEmpty()) return List.of();
                        for (StreamChunk chunk : extracted) {
                            if (chunk.kind() == StreamChunk.Kind.CONTENT && chunk.text() != null && !chunk.text().isBlank()) {
                                hasContent[0] = true;
                            }
                        }
                        return extracted;
                    });
            return chunks.concatWith(Flux.defer(() -> {
                if (!done[0]) return Flux.error(new IllegalStateException("AI响应提前断开，缺少结束帧"));
                if (!hasContent[0]) return Flux.error(new IllegalStateException("AI API返回空响应"));
                return Flux.empty();
            }));
        }).onErrorMap(error -> mapTransportError(error, userTarget));
    }

    private Flux<String> consumeSse(Flux<String> rawStream,
                                    int timeoutMs,
                                    Predicate<String> isStopFrame,
                                    Function<String, String> deltaExtractor,
                                    boolean userTarget) {
        return Flux.defer(() -> {
            boolean[] done = {false};
            boolean[] hasContent = {false};
            Flux<String> deltas = rawStream
                    .timeout(Duration.ofMillis(timeoutMs))
                    .takeUntil(data -> data != null && isStopFrame.test(data))
                    .<String>handle((data, sink) -> {
                        if (data == null || data.isBlank()) return;
                        if (isStopFrame.test(data)) {
                            done[0] = true;
                            return;
                        }
                        String text = deltaExtractor.apply(data);
                        if (text != null && !text.isEmpty()) {
                            hasContent[0] |= !text.isBlank();
                            sink.next(text);
                        }
                    });
            return deltas.concatWith(Flux.defer(() -> {
                if (!done[0]) return Flux.error(new IllegalStateException("AI响应提前断开，缺少结束帧"));
                if (!hasContent[0]) return Flux.error(new IllegalStateException("AI API返回空响应"));
                return Flux.empty();
            }));
        }).onErrorMap(error -> mapTransportError(error, userTarget));
    }

    private Throwable mapTransportError(Throwable error, boolean userTarget) {
        if (error instanceof BusinessException) {
            return error;
        }
        // 上游错误正文可能含请求数据或密钥碎片；日志和前端只传递状态与本地错误说明。
        if (error instanceof WebClientResponseException http) {
            log.warn("AI服务返回 HTTP {}", http.getStatusCode().value());
            return new IllegalStateException("AI服务调用失败: HTTP " + http.getStatusCode().value());
        }
        if (error instanceof TimeoutException) {
            return new IllegalStateException("AI服务响应超时");
        }
        if (error instanceof IllegalStateException) {
            return error;
        }
        log.warn("AI服务连接失败: {}", error.getClass().getSimpleName());
        return new IllegalStateException(userTarget
                ? "AI服务连接失败，请检查个人 Base URL、协议与网络连通性"
                : "AI服务连接失败，请检查 AI_BASE_URL 和网络连接");
    }

    private void applyTargetAuthHeaders(HttpHeaders headers, AiCallTarget target) {
        // 先彻底清除全局默认鉴权头，防止服务端环境变量密钥意外发往用户个人网关
        headers.remove(HttpHeaders.AUTHORIZATION);
        headers.remove("x-api-key");
        headers.remove("anthropic-version");
        headers.set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        headers.set(HttpHeaders.USER_AGENT, aiProperties.getUserAgent());
        String key = target.apiKey().trim();
        if (target.protocol() == AiProtocol.ANTHROPIC) {
            headers.set("x-api-key", key);
            headers.set("anthropic-version", ANTHROPIC_VERSION);
        } else {
            headers.setBearerAuth(key);
        }
    }

    private Map<String, Object> buildOpenAiPayload(AiCallTarget target,
                                                   String systemPrompt,
                                                   List<ImageInput> images,
                                                   String userPrompt,
                                                   boolean pingMode) {
        Object userContent;
        if (images.isEmpty()) {
            userContent = userPrompt;
        } else {
            List<Object> blocks = new ArrayList<>();
            for (ImageInput img : images) {
                blocks.add(ChatCompletionRequest.ImageBlock.base64(img.mediaType(), img.base64()));
            }
            blocks.add(ChatCompletionRequest.TextBlock.of(userPrompt));
            userContent = blocks;
        }
        List<Map<String, Object>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        messages.add(Map.of("role", "user", "content", userContent));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", target.model());
        body.put("messages", messages);
        body.put("max_tokens", pingMode ? 32 : 16384);
        body.put("temperature", 1.0);
        body.put("stream", true);
        ReasoningEffort effort = pingMode ? ReasoningEffort.LOW : target.reasoningEffort();
        body.put("reasoning_effort", effort.code());
        return body;
    }

    private Map<String, Object> buildAnthropicPayload(AiCallTarget target,
                                                      String systemPrompt,
                                                      List<ImageInput> images,
                                                      String userPrompt,
                                                      boolean pingMode) {
        Object userContent;
        if (images.isEmpty()) {
            userContent = userPrompt;
        } else {
            List<Object> blocks = new ArrayList<>();
            for (ImageInput img : images) {
                blocks.add(Map.of(
                        "type", "image",
                        "source", Map.of(
                                "type", "base64",
                                "media_type", img.mediaType(),
                                "data", img.base64())));
            }
            blocks.add(Map.of("type", "text", "text", userPrompt));
            userContent = blocks;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", target.model());
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            body.put("system", systemPrompt);
        }
        body.put("messages", List.of(Map.of("role", "user", "content", userContent)));
        body.put("stream", true);
        if (pingMode) {
            body.put("max_tokens", 32);
        } else {
            ReasoningEffort effort = target.reasoningEffort();
            body.put("max_tokens", effort.anthropicMaxTokens());
            if (effort.anthropicBudgetTokens() > 0) {
                body.put("thinking", Map.of(
                        "type", "enabled",
                        "budget_tokens", effort.anthropicBudgetTokens()));
            }
        }
        return body;
    }

    private boolean isAnthropicStopFrame(String data) {
        if ("[DONE]".equals(data.trim())) {
            return true;
        }
        try {
            JsonNode node = objectMapper.readTree(data);
            return node != null && "message_stop".equals(node.path("type").asText());
        } catch (JsonProcessingException ignored) {
            return false;
        }
    }

    /** 仅输出 OpenAI 回答 content；reasoning_content、角色帧与 usage 帧不作为答案。 */
    String extractDelta(String data) {
        for (StreamChunk chunk : extractOpenAiChunks(data)) {
            if (chunk.kind() == StreamChunk.Kind.CONTENT) {
                return chunk.text();
            }
        }
        return null;
    }

    /** 解析 OpenAI 兼容 SSE 帧，分别提取思考流（reasoning_content / reasoning）与正文流（content）。 */
    List<StreamChunk> extractOpenAiChunks(String data) {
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
            if (node.has("usage")) return List.of();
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

        List<StreamChunk> result = new ArrayList<>(2);
        JsonNode reasoning = delta.path("reasoning_content");
        if (reasoning.isMissingNode() || reasoning.isNull()) {
            reasoning = delta.path("reasoning");
        }
        if (reasoning.isTextual() && !reasoning.asText().isEmpty()) {
            result.add(StreamChunk.reasoning(reasoning.asText()));
        }

        JsonNode content = delta.path("content");
        if (!content.isMissingNode() && !content.isNull()) {
            if (!content.isTextual()) throw new IllegalStateException("AI响应 content 类型错误");
            if (!content.asText().isEmpty()) {
                result.add(StreamChunk.content(content.asText()));
            }
        }
        return result;
    }

    /** 解析 Anthropic `/v1/messages` SSE 事件：仅输出 `text_delta`，跳过 `thinking_delta` 等内部帧。 */
    String extractAnthropicDelta(String data) {
        for (StreamChunk chunk : extractAnthropicChunks(data)) {
            if (chunk.kind() == StreamChunk.Kind.CONTENT) {
                return chunk.text();
            }
        }
        return null;
    }

    /** 解析 Anthropic `/v1/messages` SSE 事件，分别提取 `thinking_delta` 与 `text_delta`。 */
    List<StreamChunk> extractAnthropicChunks(String data) {
        final JsonNode node;
        try {
            node = objectMapper.readTree(data);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI返回了无效的 SSE JSON 数据");
        }
        if (node == null || !node.isObject()) throw new IllegalStateException("AI返回了无效的响应结构");
        String type = node.path("type").asText();
        if ("error".equals(type) || node.has("error")) {
            throw new IllegalStateException("AI服务返回错误事件，请检查账户、模型和配额");
        }
        switch (type) {
            case "content_block_delta" -> {
                JsonNode delta = node.path("delta");
                if (!delta.isObject()) {
                    throw new IllegalStateException("AI响应缺少 delta 对象");
                }
                String deltaType = delta.path("type").asText();
                if ("text_delta".equals(deltaType)) {
                    JsonNode text = delta.path("text");
                    if (text.isMissingNode() || text.isNull()) return List.of();
                    if (!text.isTextual()) throw new IllegalStateException("AI响应 text 类型错误");
                    return text.asText().isEmpty() ? List.of() : List.of(StreamChunk.content(text.asText()));
                }
                if ("thinking_delta".equals(deltaType)) {
                    JsonNode thinking = delta.path("thinking");
                    if (thinking.isTextual() && !thinking.asText().isEmpty()) {
                        return List.of(StreamChunk.reasoning(thinking.asText()));
                    }
                }
                return List.of();
            }
            case "message_delta" -> {
                String stopReason = node.path("delta").path("stop_reason").asText("");
                if ("max_tokens".equals(stopReason)) {
                    throw new IllegalStateException("AI输出达到 token 上限，回答被截断");
                }
                return List.of();
            }
            case "message_start", "content_block_start", "content_block_stop", "ping", "message_stop" -> {
                return List.of();
            }
            default -> throw new IllegalStateException("AI返回了未识别的事件类型");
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
            log.error("解析AI返回的JSON失败");
            throw new RuntimeException("AI返回的JSON格式错误");
        }
    }

    /**
     * 剥离模型返回中的 Markdown 代码围栏与 JSON 前后的多余文字。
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
