package com.example.learning.security;

import com.example.learning.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/** 将生产发布所需的安全配置在启动期一次性拒绝，而非首次请求时才暴露。 */
@Component
@RequiredArgsConstructor
public class SecurityStartupValidator {

    private final Environment environment;
    private final SecurityProperties securityProperties;
    private final AppProperties appProperties;

    @jakarta.annotation.PostConstruct
    void validate() {
        boolean production = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        securityProperties.validateForEnvironment(production);
        if (!production) {
            return;
        }
        validateJwtConfiguration();
        requireTrue("app.upload.clamav.enabled", "生产环境必须启用 ClamAV");
        requireTrue("app.upload.clamav.required", "生产环境必须要求 ClamAV 扫描成功");
        requireNonBlank("app.upload.clamav.host", "生产环境必须配置 CLAMAV_HOST");
        requirePositivePort("app.upload.clamav.port");
        requireBoolean("app.upload.cleanup.dry-run", "UPLOAD_CLEANUP_DRY_RUN 必须是 true 或 false");
    }

    private void requireTrue(String key, String message) {
        if (!Boolean.parseBoolean(environment.getProperty(key))) {
            throw new IllegalStateException(message);
        }
    }

    private void requireNonBlank(String key, String message) {
        String value = environment.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(message);
        }
    }

    private void requireBoolean(String key, String message) {
        String value = environment.getProperty(key);
        if (value == null || !("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value))) {
            throw new IllegalStateException(message);
        }
    }

    private void validateJwtConfiguration() {
        AppProperties.Jwt jwt = appProperties.jwt();
        if (jwt == null || jwt.secret() == null || jwt.secret().isBlank()) {
            throw new IllegalStateException("生产环境必须配置 JWT_SECRET");
        }
        if (jwt.secret().getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET 必须至少为32字节");
        }
        if (!jwt.hasPositiveTtls()) {
            throw new IllegalStateException("JWT TTL 必须为正数");
        }
    }

    private void requirePositivePort(String key) {
        try {
            int port = Integer.parseInt(environment.getRequiredProperty(key));
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException exception) {
            throw new IllegalStateException("CLAMAV_PORT 必须是有效端口", exception);
        }
    }
}
