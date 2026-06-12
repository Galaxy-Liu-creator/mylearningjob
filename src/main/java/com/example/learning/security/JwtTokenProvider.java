package com.example.learning.security;

import com.example.learning.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * JWT 签发与解析（HS256，claims: sub=username, uid, role, jti, type）。
 */
@Component
public class JwtTokenProvider {

    public static final String CLAIM_UID = "uid";
    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_TYPE = "type";
    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private final SecretKey key;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;

    public JwtTokenProvider(AppProperties properties) {
        this.key = Keys.hmacShaKeyFor(properties.jwt().secret().getBytes(StandardCharsets.UTF_8));
        this.accessTokenTtl = properties.jwt().accessTokenTtl();
        this.refreshTokenTtl = properties.jwt().refreshTokenTtl();
    }

    public String createAccessToken(Long uid, String username, String role) {
        return createToken(uid, username, role, TYPE_ACCESS, accessTokenTtl);
    }

    public String createRefreshToken(Long uid, String username, String role) {
        return createToken(uid, username, role, TYPE_REFRESH, refreshTokenTtl);
    }

    private String createToken(Long uid, String username, String role, String type, Duration ttl) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(username)
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_UID, uid)
                .claim(CLAIM_ROLE, role)
                .claim(CLAIM_TYPE, type)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * 解析并校验签名/有效期。
     *
     * @throws io.jsonwebtoken.ExpiredJwtException token 过期
     * @throws io.jsonwebtoken.JwtException        token 非法
     */
    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public Long getUid(Claims claims) {
        Object uid = claims.get(CLAIM_UID);
        return uid == null ? null : ((Number) uid).longValue();
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }
}
