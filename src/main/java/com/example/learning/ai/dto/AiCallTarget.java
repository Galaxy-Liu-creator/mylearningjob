package com.example.learning.ai.dto;

/**
 * 单次 AI 请求解析后的个人目标端点与密钥（绝不在日志或 toString 中输出明文 apiKey）。
 */
public record AiCallTarget(
        AiProtocol protocol,
        String baseUrl,
        String apiKey,
        String model,
        ReasoningEffort reasoningEffort,
        String providerName
) {
    public String displayLabel() {
        return model + " · " + reasoningEffort.label();
    }

    @Override
    public String toString() {
        return "AiCallTarget[protocol=" + protocol
                + ", baseUrl=" + baseUrl
                + ", apiKey=***"
                + ", model=" + model
                + ", reasoningEffort=" + reasoningEffort
                + ", providerName=" + providerName + "]";
    }
}
