package com.example.learning.ai.dto;

public record TestAiProviderResultVO(
        boolean ok,
        long latencyMs,
        String endpointPreview,
        String model,
        String message
) {
}
