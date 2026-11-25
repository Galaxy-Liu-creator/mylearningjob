package com.example.learning.ai.client;

import com.example.learning.ai.config.AiProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class AiClientStreamTest {
    private final AiClient client = new AiClient(null, new AiProperties(), new ObjectMapper());

    @Test
    void extractsAnswerAndIgnoresReasoningRoleAndUsage() {
        assertEquals("你好", client.extractDelta("{\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}"));
        assertNull(client.extractDelta("{\"choices\":[{\"delta\":{\"reasoning_content\":\"思考\"}}]}"));
        assertNull(client.extractDelta("{\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":null}}]}"));
        assertNull(client.extractDelta("{\"choices\":[],\"usage\":{\"total_tokens\":10}}"));
        assertNull(client.extractDelta("{\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}"));
    }

    @Test
    void detailedExtractorsCaptureOpenAiReasoningAndAnthropicThinkingSeparatelyFromContent() {
        var r1 = client.extractOpenAiChunks("{\"choices\":[{\"delta\":{\"reasoning_content\":\"先梳理概念\"}}]}");
        assertEquals(1, r1.size());
        assertEquals(AiClient.StreamChunk.Kind.REASONING, r1.get(0).kind());
        assertEquals("先梳理概念", r1.get(0).text());

        var r2 = client.extractOpenAiChunks("{\"choices\":[{\"delta\":{\"reasoning\":\"备用思考字段\"}}]}");
        assertEquals(1, r2.size());
        assertEquals(AiClient.StreamChunk.Kind.REASONING, r2.get(0).kind());
        assertEquals("备用思考字段", r2.get(0).text());

        var c1 = client.extractOpenAiChunks("{\"choices\":[{\"delta\":{\"content\":\"正式回答\"}}]}");
        assertEquals(1, c1.size());
        assertEquals(AiClient.StreamChunk.Kind.CONTENT, c1.get(0).kind());
        assertEquals("正式回答", c1.get(0).text());

        var anthThink = client.extractAnthropicChunks(
                "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"分析用户态与内核态\"}}");
        assertEquals(1, anthThink.size());
        assertEquals(AiClient.StreamChunk.Kind.REASONING, anthThink.get(0).kind());
        assertEquals("分析用户态与内核态", anthThink.get(0).text());

        var anthText = client.extractAnthropicChunks(
                "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"结论如下\"}}");
        assertEquals(1, anthText.size());
        assertEquals(AiClient.StreamChunk.Kind.CONTENT, anthText.get(0).kind());
        assertEquals("结论如下", anthText.get(0).text());
    }

    @Test
    void rejectsMalformedErrorsAndTruncatedOutput() {
        for (String chunk : new String[]{"not-json{{{", "null", "{}", "{\"choices\":[]}",
                "{\"error\":{\"message\":\"upstream secret\"}}",
                "{\"choices\":[{\"delta\":{},\"finish_reason\":\"length\"}]}",
                "{\"choices\":[{\"delta\":{},\"finish_reason\":\"content_filter\"}]}",
                "{\"choices\":[{\"delta\":{\"content\":123}}]}"}) {
            IllegalStateException error = assertThrows(IllegalStateException.class, () -> client.extractDelta(chunk));
            assertFalse(error.getMessage().contains("upstream secret"));
        }
    }

    @Test
    void doneCancelsConnectionEvenWhenGatewayKeepsItOpen() {
        AiClient streaming = streamingClient("data: {\"choices\":[{\"delta\":{\"content\":\"[DONE] 正文\"}}]}\n\n"
                + "data: [DONE]\n\n", 1000);
        assertEquals("[DONE] 正文", String.join("", streaming.chatCompletionStream("sys", "user")
                .collectList().block(Duration.ofSeconds(2))));
    }

    @Test
    void stalledConnectionFailsWithExplicitTimeout() {
        AiClient streaming = streamingClient("", 30);
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> streaming.chatCompletionStream("sys", "user").blockLast(Duration.ofSeconds(2)));
        assertTrue(error.getMessage().contains("超时"));
    }

    private AiClient streamingClient(String frames, int timeout) {
        AiProperties properties = new AiProperties();
        properties.setApiKey("test-only-key");
        properties.setTimeout(timeout);
        WebClient webClient = WebClient.builder().exchangeFunction(request -> Mono.just(
                ClientResponse.create(org.springframework.http.HttpStatus.OK)
                        .header("Content-Type", "text/event-stream")
                        .body(Flux.concat(Flux.just(DefaultDataBufferFactory.sharedInstance
                                .wrap(frames.getBytes(StandardCharsets.UTF_8))), Flux.never()))
                        .build())).build();
        return new AiClient(webClient, properties, new ObjectMapper());
    }
}
