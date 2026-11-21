package com.example.learning.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateAiPreferenceRequest(
        Long activeProviderId,
        @Size(max = 120, message = "模型名称过长")
        String activeModel,
        @NotBlank(message = "请指定思考强度")
        String reasoningEffort
) {
}
