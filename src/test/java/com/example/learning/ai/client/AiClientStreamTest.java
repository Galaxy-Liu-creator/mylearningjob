package com.example.learning.ai.client;

import com.example.learning.ai.config.AiProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AiClient SSE chunk 解析单测（extractDelta 为包级可见，直接构造实例测试）。
 */
class AiClientStreamTest {

    private final AiClient client = new AiClient(null, new AiProperties(), new ObjectMapper());

    @Test
    void extractDelta_openAiDeltaFormat() {
        String chunk = "{\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}";
        assertEquals("你好", client.extractDelta(chunk));
    }

    @Test
    void extractDelta_fullMessageFormat() {
        String chunk = "{\"choices\":[{\"message\":{\"content\":\"完整消息\"}}]}";
        assertEquals("完整消息", client.extractDelta(chunk));
    }

    @Test
    void extractDelta_usageControlFrame_returnsNull() {
        String chunk = "{\"usage\":{\"total_tokens\":100},\"choices\":[]}";
        assertNull(client.extractDelta(chunk));
    }

    @Test
    void extractDelta_emptyDelta_returnsNull() {
        String chunk = "{\"choices\":[{\"delta\":{}}]}";
        assertNull(client.extractDelta(chunk));
    }

    @Test
    void extractDelta_malformedJson_returnsNullNotThrow() {
        assertNull(client.extractDelta("not-json{{{"));
    }
}
