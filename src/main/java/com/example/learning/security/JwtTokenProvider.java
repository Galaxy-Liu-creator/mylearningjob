package com.example.learning.security;

import com.example.learning.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;
import org.springframework.core.env.Environment;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.util.Set;
import java.util.UUID;

/**
 * JWT 签发与解析（HS256，claims: sub=username, uid, role, jti, type）。
 */
@Component
public class JwtTokenProvider {

    /** 历史示例密钥的不可逆指纹；仓库不再保存可用示例密钥明文。 */
    private static final Set<String> DENIED_SECRET_FINGERPRINTS = Set.of(
            "808ce0e271d2944804861db89d89d0042dd9636c2d5f8bc95d0df6b40bd8134e",
            "451b3b6beba12c89f1ca703d4776786191acd555d2698dbb93de4260aaab7764"
    );

    public static final String CLAIM_UID = "uid";
    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_TYPE = "type";
    public static final String CLAIM_SESSION_VERSION = "sv";
    public static final String CLAIM_SESSION_ID = "sid";
    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private final SecretKey key;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;

    public JwtTokenProvider(AppProperties properties, Environment environment) {
        String secret = properties.jwt() == null ? null : properties.jwt().secret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET 未配置，应用拒绝启动");
        }
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET 必须至少为32字节");
        }
        if (DENIED_SECRET_FINGERPRINTS.contains(secretFingerprint(secret))) {
            throw new IllegalStateException("JWT_SECRET 仍在使用仓库历史示例值");
        }
        if (properties.jwt().accessTokenTtl() == null || properties.jwt().accessTokenTtl().isNegative()
                || properties.jwt().accessTokenTtl().isZero()) {
            throw new IllegalStateException("access-token-ttl 必须为正数");
        }
        if (properties.jwt().refreshTokenTtl() == null || properties.jwt().refreshTokenTtl().isNegative()
                || properties.jwt().refreshTokenTtl().isZero()) {
            throw new IllegalStateException("refresh-token-ttl 必须为正数");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.accessTokenTtl = properties.jwt().accessTokenTtl();
        this.refreshTokenTtl = properties.jwt().refreshTokenTtl();
    }

    public String createAccessToken(Long uid, String username, String role) {
        return createAccessToken(uid, username, role, 0L);
    }

    public String createAccessToken(Long uid, String username, String role, Long sessionVersion) {
        return createAccessToken(uid, username, role, sessionVersion, null);
    }

    public String createAccessToken(Long uid, String username, String role, Long sessionVersion, String sid) {
        return createToken(uid, username, role, sessionVersion, sid, TYPE_ACCESS, accessTokenTtl);
    }

    public String createRefreshToken(Long uid, String username, String role) {
        return createRefreshToken(uid, username, role, 0L);
    }

    public String createRefreshToken(Long uid, String username, String role, Long sessionVersion) {
        return createRefreshToken(uid, username, role, sessionVersion, null);
    }

    public String createRefreshToken(Long uid, String username, String role, Long sessionVersion, String sid) {
        return createToken(uid, username, role, sessionVersion, sid, TYPE_REFRESH, refreshTokenTtl);
    }

    private String createToken(Long uid, String username, String role, Long sessionVersion, String sid,
                               String type, Duration ttl) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject(username)
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_UID, uid)
                .claim(CLAIM_ROLE, role)
                .claim(CLAIM_TYPE, type)
                .claim(CLAIM_SESSION_VERSION, sessionVersion == null ? 0L : sessionVersion);
        if (sid != null) builder.claim(CLAIM_SESSION_ID, sid);
        return builder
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

    public long getSessionVersion(Claims claims) {
        Object version = claims.get(CLAIM_SESSION_VERSION);
        return version == null ? 0L : ((Number) version).longValue();
    }

    public String getSessionId(Claims claims) {
        return claims.get(CLAIM_SESSION_ID, String.class);
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    private String secretFingerprint(String secret) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(secret.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("无法校验 JWT_SECRET 指纹", exception);
        }
    }
}
