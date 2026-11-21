package com.example.learning.ai.client;

import com.example.learning.ai.config.AiClientConfig;
import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.dto.AiProtocol;
import com.example.learning.ai.dto.ReasoningEffort;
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

/** 验证 BYOK 多协议（OpenAI 兼容 / Anthropic）、思考强度、不泄露全局 Key 及防重定向。 */
class AiClientByokProtocolHttpTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<Captured> captured = new AtomicReference<>();
    private HttpServer server;
    private AiProperties properties;
    private volatile String reply = "";
    private volatile int status = 200;
    private volatile String redirectLocation;

    private record Captured(String method, String path, Headers headers, String body) {
    }

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            captured.set(new Captured(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders(),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            if (redirectLocation != null) {
                exchange.getResponseHeaders().set("Location", redirectLocation);
                exchange.sendResponseHeaders(302, -1);
                exchange.close();
                return;
            }
            byte[] body = reply.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
            exchange.sendResponseHeaders(status, body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        properties = new AiProperties();
        properties.setApiKey("host-owner-secret-key-never-leak");
        properties.setAllowPrivateUrls(true);
        properties.setTimeout(3000);
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private AiClient client() {
        return new AiClient(new AiClientConfig().aiWebClient(properties), properties, mapper);
    }

    private String baseUrl(String suffix) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + suffix;
    }

    @Test
    void anthropicTargetSendsXApiKeyThinkingAndParsesTextDeltaWithoutHostAuthHeader() throws Exception {
        reply = """
                event: message_start
                data: {"type":"message_start","message":{"id":"msg_1"}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"内部推理"}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"拥塞"}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"控制"}}

                event: message_delta
                data: {"type":"message_delta","delta":{"stop_reason":"end_turn"}}

                event: message_stop
                data: {"type":"message_stop"}

                """;

        AiCallTarget target = new AiCallTarget(
                AiProtocol.ANTHROPIC,
                baseUrl(""),
                "sk-ant-user-personal-key",
                "claude-3-7-sonnet-20250219",
                ReasoningEffort.XHIGH,
                "Anthropic");

        String result = String.join("", client().chatCompletionStream(
                        target,
                        "系统指令",
                        List.of(new AiClient.ImageInput("image/png", "aGk=")),
                        "解释图中的协议")
                .collectList()
                .block());

        assertEquals("拥塞控制", result);
        Captured req = captured.get();
        assertEquals("/v1/messages", req.path());
        assertEquals("sk-ant-user-personal-key", req.headers().getFirst("x-api-key"));
        assertEquals(AiClient.ANTHROPIC_VERSION, req.headers().getFirst("anthropic-version"));
        assertNull(req.headers().getFirst("Authorization"), "绝不能把全局 Bearer 密钥发往 Anthropic/个人网关");

        JsonNode body = mapper.readTree(req.body());
        assertEquals("claude-3-7-sonnet-20250219", body.path("model").asText());
        assertEquals("enabled", body.at("/thinking/type").asText());
        assertEquals(ReasoningEffort.XHIGH.anthropicBudgetTokens(), body.at("/thinking/budget_tokens").asInt());
        assertEquals("image", body.at("/messages/0/content/0/type").asText());
        assertEquals("base64", body.at("/messages/0/content/0/source/type").asText());
    }

    @Test
    void anthropicLowEffortOmitsThinkingConfig() throws Exception {
        reply = """
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"OK"}}

                data: {"type":"message_stop"}

                """;
        AiCallTarget target = new AiCallTarget(
                AiProtocol.ANTHROPIC,
                baseUrl("/v1"),
                "sk-ant-low",
                "claude-3-5-haiku",
                ReasoningEffort.LOW,
                "Anthropic");

        assertEquals("OK", client().chatCompletion(target, "sys", "hi"));
        Captured req = captured.get();
        assertEquals("/v1/messages", req.path());
        assertFalse(mapper.readTree(req.body()).has("thinking"));
    }

    @Test
    void openAiTargetUsesUserKeyReasoningEffortAndConnectivityTest() throws Exception {
        reply = "data: " + mapper.writeValueAsString(Map.of(
                "choices", List.of(Map.of("delta", Map.of("content", "OK"))))) + "\n\n"
                + "data: [DONE]\n\n";

        AiCallTarget target = new AiCallTarget(
                AiProtocol.OPENAI,
                baseUrl("/v1"),
                "sk-user-only-key",
                "deepseek-reasoner",
                ReasoningEffort.XHIGH,
                "DeepSeek");

        long latency = client().testConnection(target);
        assertTrue(latency >= 1L);
        Captured pingReq = captured.get();
        assertEquals("Bearer sk-user-only-key", pingReq.headers().getFirst("Authorization"));
        assertEquals("low", mapper.readTree(pingReq.body()).path("reasoning_effort").asText());

        client().chatCompletionStream(target, "sys", "question").collectList().block();
        Captured chatReq = captured.get();
        assertEquals("xhigh", mapper.readTree(chatReq.body()).path("reasoning_effort").asText());
        assertFalse(chatReq.headers().getFirst("Authorization").contains("host-owner-secret-key"));
    }

    @Test
    void redirectResponseIsRejectedWithoutFollowing() {
        redirectLocation = "http://169.254.169.254/latest/meta-data";
        AiCallTarget target = new AiCallTarget(
                AiProtocol.OPENAI,
                baseUrl("/v1"),
                "sk-user",
                "deepseek-chat",
                ReasoningEffort.HIGH,
                "Gateway");
        assertThrows(RuntimeException.class, () -> client().testConnection(target));
    }
}
