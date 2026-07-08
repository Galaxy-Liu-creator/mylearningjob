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
    void extractDelta_anthropicContentBlockDelta() {
        String chunk = "{\"type\":\"content_block_delta\",\"index\":0,"
                + "\"delta\":{\"type\":\"text_delta\",\"text\":\"你好\"}}";
        assertEquals("你好", client.extractDelta(chunk));
    }

    @Test
    void extractDelta_anthropicMessageStart_returnsNull() {
        String chunk = "{\"type\":\"message_start\",\"message\":{\"role\":\"assistant\",\"content\":[]}}";
        assertNull(client.extractDelta(chunk));
    }

    @Test
    void extractDelta_anthropicPing_returnsNull() {
        assertNull(client.extractDelta("{\"type\":\"ping\"}"));
    }

    @Test
    void extractDelta_anthropicContentBlockStart_returnsNull() {
        String chunk = "{\"type\":\"content_block_start\",\"index\":0,"
                + "\"content_block\":{\"type\":\"text\",\"text\":\"\"}}";
        assertNull(client.extractDelta(chunk));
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

    @Test
    void isMessageStop_matchesStopFrame() {
        assertTrue(client.isMessageStop("{\"type\":\"message_stop\"}"));
    }

    @Test
    void isMessageStop_ignoresDeltaTextMentioningStop() {
        // 回答正文里恰好出现 message_stop 字样时不能误判为流结束
        String chunk = "{\"type\":\"content_block_delta\",\"index\":0,"
                + "\"delta\":{\"type\":\"text_delta\",\"text\":\"message_stop\"}}";
        assertFalse(client.isMessageStop(chunk));
    }

    @Test
    void isMessageStop_malformedOrNull_returnsFalse() {
        assertFalse(client.isMessageStop("message_stop{{{"));
        assertFalse(client.isMessageStop(null));
    }
}
