package com.example.learning.security;

import java.time.Instant;

/**
 * 认证主体：由 JwtAuthenticationFilter 解析 accessToken 后放入 SecurityContext。
 */
public record AuthUser(Long id, String username, String role, String jti, Instant expiresAt, String sid) {
    public AuthUser(Long id, String username, String role, String jti, Instant expiresAt) {
        this(id, username, role, jti, expiresAt, null);
    }
}
