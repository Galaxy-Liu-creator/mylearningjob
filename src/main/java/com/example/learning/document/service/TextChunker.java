package com.example.learning.document.service;

import java.util.ArrayList;
import java.util.List;

/**
 * 文本分块工具：超长文档按段落边界切块，供 AI 逐块抽取。
 * 单段超过块大小时按字符数硬切，保证任何输入都能切完。
 */
public final class TextChunker {

    private TextChunker() {
    }

    /**
     * @param text      原始文本
     * @param chunkSize 每块目标字符数（按段落边界聚合，不会严格等于该值）
     */
    public static List<String> split(String text, int chunkSize) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }
        if (chunkSize <= 0) {
            throw new IllegalArgumentException("chunkSize 必须为正数");
        }

        StringBuilder current = new StringBuilder();
        for (String paragraph : text.split("\n")) {
            // 单段就超限：先冲刷缓冲，再对该段硬切
            if (paragraph.length() > chunkSize) {
                flush(chunks, current);
                for (int start = 0; start < paragraph.length(); start += chunkSize) {
                    chunks.add(paragraph.substring(start, Math.min(paragraph.length(), start + chunkSize)));
                }
                continue;
            }
            if (current.length() + paragraph.length() + 1 > chunkSize) {
                flush(chunks, current);
            }
            if (current.length() > 0) {
                current.append('\n');
            }
            current.append(paragraph);
        }
        flush(chunks, current);
        return chunks;
    }

    private static void flush(List<String> chunks, StringBuilder current) {
        String content = current.toString().strip();
        if (!content.isEmpty()) {
            chunks.add(content);
        }
        current.setLength(0);
    }
}
