package com.example.learning.security;

import com.example.learning.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtTokenProviderSecurityTest {
    private AppProperties properties(String secret) {
        return new AppProperties(new AppProperties.Jwt(secret, Duration.ofMinutes(5), Duration.ofDays(7)),
                new AppProperties.Upload("./upload", "/upload"), new AppProperties.Cors("http://localhost"));
    }

    @Test
    void rejectsMissingAndWeakSecrets() {
        assertThrows(IllegalStateException.class, () -> new JwtTokenProvider(properties(""), new MockEnvironment()));
        assertThrows(IllegalStateException.class, () -> new JwtTokenProvider(properties("too-short"), new MockEnvironment()));
    }

    @Test
    void rejectsDevelopmentSecretInProduction() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> new JwtTokenProvider(properties(
                "dev-only-elite-academy-jwt-secret-change-before-sharing-2026"), environment));
    }

    @Test
    void randomStrongSecretSignsSessionBoundTokens() {
        JwtTokenProvider provider = new JwtTokenProvider(properties(
                "test-random-key-material-2026-08-12-64-characters-long-and-safe"), new MockEnvironment());
        String token = provider.createAccessToken(7L, "alice", "ROLE_USER", 3L, "session-id");
        var claims = provider.parse(token);
        assertEquals(7L, provider.getUid(claims));
        assertEquals(3L, provider.getSessionVersion(claims));
        assertEquals("session-id", provider.getSessionId(claims));
    }
}
