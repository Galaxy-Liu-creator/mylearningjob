package com.example.learning.ai.dto;

import jakarta.validation.constraints.Size;

public record TestAiProviderRequest(
        Long providerId,
        String protocol,
        @Size(max = 500, message = "Base URL 过长")
        String baseUrl,
        @Size(max = 512, message = "API Key 过长")
        String apiKey,
        @Size(max = 120, message = "模型 ID 过长")
        String model
) {
}
