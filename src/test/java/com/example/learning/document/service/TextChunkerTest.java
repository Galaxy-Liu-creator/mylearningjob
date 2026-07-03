package com.example.learning.document.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TextChunker 分块工具单测。
 */
class TextChunkerTest {

    @Test
    void nullOrBlank_returnsEmpty() {
        assertTrue(TextChunker.split(null, 100).isEmpty());
        assertTrue(TextChunker.split("   \n  ", 100).isEmpty());
    }

    @Test
    void shortText_singleChunk() {
        List<String> chunks = TextChunker.split("第一段\n第二段", 100);
        assertEquals(1, chunks.size());
        assertEquals("第一段\n第二段", chunks.get(0));
    }

    @Test
    void splitsAtParagraphBoundary_noChunkExceedsSize() {
        String text = String.join("\n", "a".repeat(40), "b".repeat(40), "c".repeat(40));
        List<String> chunks = TextChunker.split(text, 90);

        assertEquals(2, chunks.size());
        assertEquals("a".repeat(40) + "\n" + "b".repeat(40), chunks.get(0));
        assertEquals("c".repeat(40), chunks.get(1));
        chunks.forEach(c -> assertTrue(c.length() <= 90));
    }

    @Test
    void oversizedParagraph_hardSplit() {
        List<String> chunks = TextChunker.split("x".repeat(250), 100);

        assertEquals(3, chunks.size());
        assertEquals(100, chunks.get(0).length());
        assertEquals(100, chunks.get(1).length());
        assertEquals(50, chunks.get(2).length());
    }

    @Test
    void contentPreserved_afterSplit() {
        String text = String.join("\n", "段落一内容", "段落二内容", "段落三内容");
        List<String> chunks = TextChunker.split(text, 12);

        String rejoined = String.join("\n", chunks);
        assertEquals(text, rejoined);
    }

    @Test
    void invalidChunkSize_throws() {
        assertThrows(IllegalArgumentException.class, () -> TextChunker.split("abc", 0));
    }
}
