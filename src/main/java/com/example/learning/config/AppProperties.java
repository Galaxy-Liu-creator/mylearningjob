package com.example.learning.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * application.yml 中 app.* 配置绑定。
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Upload upload, Cors cors) {

    public record Jwt(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {
    }

    public record Upload(String dir, String urlPrefix) {
    }

    public record Cors(String allowedOrigins) {
    }
}
