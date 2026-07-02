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
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + aiProperties.getApiKey())
                // 固定 User-Agent，便于中转站「客户端白名单」放行（见 AiProperties.userAgent）
                .defaultHeader(HttpHeaders.USER_AGENT, aiProperties.getUserAgent())
                .build();
    }
}
