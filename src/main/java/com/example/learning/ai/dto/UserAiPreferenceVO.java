package com.example.learning.ai.dto;

public record UserAiPreferenceVO(
        Long activeProviderId,
        String activeModel,
        String reasoningEffort
) {
}
