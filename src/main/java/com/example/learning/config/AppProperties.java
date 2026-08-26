package com.example.learning.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * application.yml 中 app.* 配置绑定。
 */
@ConfigurationProperties(prefix = "app")
@Validated
public record AppProperties(
        @NotNull @Valid Jwt jwt,
        @Valid Upload upload,
        @Valid Cors cors
) {

    public record Jwt(
            @NotBlank(message = "JWT_SECRET 未配置") String secret,
            @NotNull Duration accessTokenTtl,
            @NotNull Duration refreshTokenTtl
    ) {
        @AssertTrue(message = "JWT access-token-ttl 和 refresh-token-ttl 必须为正数")
        public boolean hasPositiveTtls() {
            return accessTokenTtl != null && !accessTokenTtl.isNegative() && !accessTokenTtl.isZero()
                    && refreshTokenTtl != null && !refreshTokenTtl.isNegative() && !refreshTokenTtl.isZero();
        }
    }

    public record Upload(String dir, String urlPrefix) {
    }

    public record Cors(String allowedOrigins) {
    }
}
