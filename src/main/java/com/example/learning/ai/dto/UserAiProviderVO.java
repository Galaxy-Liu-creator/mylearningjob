package com.example.learning.ai.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 返回给前端的供应商视图（仅含脱敏掩码 apiKeyHint，绝不包含明文或密文密钥）。
 */
public record UserAiProviderVO(
        Long id,
        String name,
        String protocol,
        String baseUrl,
        String apiKeyHint,
        List<String> models,
        boolean enabled,
        Integer lastLatencyMs,
        LocalDateTime lastTestedAt,
        LocalDateTime updatedAt
) {
}
