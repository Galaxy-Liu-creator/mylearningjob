package com.example.learning.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;

/**
 * AI客户端配置
 */
@Configuration
public class AiClientConfig {

    @Bean
    WebClient aiWebClient(AiProperties aiProperties) {
        return WebClient.builder()
                .baseUrl(aiProperties.getBaseUrl())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                // 中转站为 Anthropic 原生端点：用 x-api-key 鉴权，而非 OpenAI 的 Authorization: Bearer
                .defaultHeader("x-api-key", aiProperties.getApiKey())
                .defaultHeader("anthropic-version", aiProperties.getAnthropicVersion())
                // 该中转站强制启用 1M 上下文，缺此 beta 头会返回 400「请启用 1m 上下文后重试」
                .defaultHeader("anthropic-beta", aiProperties.getAnthropicBeta())
                // 固定 User-Agent，便于中转站「客户端白名单」放行（见 AiProperties.userAgent）
                .defaultHeader(HttpHeaders.USER_AGENT, aiProperties.getUserAgent())
                .build();
    }
}
