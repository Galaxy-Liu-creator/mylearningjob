package com.example.learning.ai.config;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.ChatCompletionRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** 真实 loopback HTTP：核验配置、编码、路径和 SSE 解码，不依赖模型/数据库。 */
class AiClientHttpTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<Captured> captured = new AtomicReference<>();
    private HttpServer server;
    private AiProperties properties;
    private volatile String reply;
    private volatile int status = 200;

    private record Captured(String method, String path, Headers headers, String body) {}

    @BeforeEach
    void start() throws Exception {
        reply = delta("你好") + "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n"
                + "data: [DONE]\n\n";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            captured.set(new Captured(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders(), new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            byte[] body = reply.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
            exchange.sendResponseHeaders(status, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        properties = new AiProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/");
        properties.setApiKey("test-only-river-key");
        properties.setTimeout(2000);
    }

    @AfterEach
    void stop() { if (server != null) server.stop(0); }

    @Test
    void sendsBearerSystemUserAndOneVersionPrefix() throws Exception {
        assertEquals("你好", client().chatCompletion("system prompt", "user prompt", false));
        Captured request = captured.get();
        assertEquals("POST", request.method());
        assertEquals("/v1/chat/completions", request.path());
        assertEquals("Bearer test-only-river-key", request.headers().getFirst("Authorization"));
        assertEquals("EliteAcademy/1.0", request.headers().getFirst("User-Agent"));
        assertNull(request.headers().getFirst("x-api-key"));
        assertNull(request.headers().getFirst("anthropic-version"));
        JsonNode body = mapper.readTree(request.body());
        assertEquals("deepseek-ai/DeepSeek-V4.1-Flash-1017", body.path("model").asText());
        assertEquals("system", body.at("/messages/0/role").asText());
        assertEquals("system prompt", body.at("/messages/0/content").asText());
        assertEquals("user", body.at("/messages/1/role").asText());
        assertEquals("user prompt", body.at("/messages/1/content").asText());
        assertTrue(body.path("stream").asBoolean());
        assertEquals("none", body.path("reasoning_effort").asText());
        assertEquals(16384, body.path("max_tokens").asInt());
        assertFalse(body.has("system"));
        assertFalse(body.has("thinking"));
        assertFalse(body.has("response_format"));
    }

    @Test
    void serializesImageDataUrlAndTextBlocks() throws Exception {
        assertEquals(List.of("你好"), client().chatCompletionStream("sys", List.of(
                ChatCompletionRequest.ImageBlock.base64("image/png", "aGk="),
                ChatCompletionRequest.TextBlock.of("图片问题"))).collectList().block());
        JsonNode body = mapper.readTree(captured.get().body());
        assertEquals("image_url", body.at("/messages/1/content/0/type").asText());
        assertEquals("data:image/png;base64,aGk=", body.at("/messages/1/content/0/image_url/url").asText());
        assertEquals("图片问题", body.at("/messages/1/content/1/text").asText());
    }

    @Test
    void jsonModeAndWrapperRemainCompatible() throws Exception {
        reply = delta("```json\n{\"ok\":true}\n```") + "data: [DONE]\n\n";
        assertEquals(Map.of("ok", true), client().chatCompletionWithJson("JSON system", "user", Map.class));
        assertEquals("json_object", mapper.readTree(captured.get().body()).at("/response_format/type").asText());
    }

    @Test
    void rejectsIncompleteEmptyAndMalformedStreams() throws Exception {
        for (String invalid : List.of(delta("partial"), "data: [DONE]\n\n",
                "data: not-json\n\ndata: [DONE]\n\n",
                delta("partial") + "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"length\"}]}\n\ndata: [DONE]\n\n")) {
            reply = invalid;
            assertThrows(RuntimeException.class, () -> client().chatCompletion("sys", "user", false));
        }
    }

    @Test
    void propagatesHttpStatusWithoutUpstreamBody() {
        status = 401;
        reply = "sensitive-upstream-body test-only-river-key";
        RuntimeException error = assertThrows(RuntimeException.class, () -> client().chatCompletion("sys", "user", false));
        assertTrue(error.getMessage().contains("401"));
        assertFalse(error.getMessage().contains("sensitive-upstream-body"));
        assertFalse(error.getMessage().contains("test-only-river-key"));
    }

    @Test
    void blankKeyFailsBeforeNetwork() {
        properties.setApiKey(" ");
        RuntimeException error = assertThrows(RuntimeException.class, () -> client().chatCompletion("sys", "user", false));
        assertTrue(error.getMessage().contains("AI_API_KEY"));
        assertNull(captured.get());
    }

    private AiClient client() {
        return new AiClient(new AiClientConfig().aiWebClient(properties), properties, mapper);
    }

    private String delta(String content) throws Exception {
        return "data: " + mapper.writeValueAsString(Map.of("choices", List.of(Map.of("delta", Map.of("content", content))))) + "\n\n";
    }
}
