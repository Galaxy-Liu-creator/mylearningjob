package com.example.learning.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

/**
 * AI客户端配置（禁用自动重定向以配合服务端 SSRF 地址校验）
 */
@Configuration
public class AiClientConfig {

    @Bean
    public WebClient aiWebClient(AiProperties aiProperties) {
        HttpClient httpClient = HttpClient.create()
                .followRedirect(false);
        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .baseUrl(aiProperties.getBaseUrl().replaceAll("/+$", ""))
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                // 固定 User-Agent，便于中转站「客户端白名单」放行；鉴权头由 AiClient 按每次请求目标显式写入，避免泄露到个人端点
                .defaultHeader(HttpHeaders.USER_AGENT, aiProperties.getUserAgent())
                .build();
    }
}
