package com.example.learning.security.session;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthSessionService {
    private final AuthSessionRepository repository;

    @Transactional
    public String create(Long userId, String refreshToken, Duration ttl, String ip, String userAgent) {
        AuthSession session = new AuthSession();
        session.setSid(UUID.randomUUID().toString());
        session.setUserId(userId);
        session.setRefreshTokenHash(hash(refreshToken));
        session.setDeviceSummary(deviceSummary(userAgent));
        session.setUserAgentHash(hash(userAgent == null ? "" : userAgent));
        session.setIpAddress(limit(ip, 64));
        LocalDateTime now = LocalDateTime.now();
        session.setCreatedAt(now);
        session.setLastActiveAt(now);
        session.setExpiresAt(now.plus(ttl));
        repository.save(session);
        return session.getSid();
    }

    @Transactional
    public void createWithSid(String sid, Long userId, String refreshToken, Duration ttl, String ip, String userAgent) {
        AuthSession session = new AuthSession();
        session.setSid(sid);
        session.setUserId(userId);
        session.setRefreshTokenHash(hash(refreshToken));
        session.setDeviceSummary(deviceSummary(userAgent));
        session.setUserAgentHash(hash(userAgent == null ? "" : userAgent));
        session.setIpAddress(limit(ip, 64));
        LocalDateTime now = LocalDateTime.now();
        session.setCreatedAt(now);
        session.setLastActiveAt(now);
        session.setExpiresAt(now.plus(ttl));
        repository.save(session);
    }

    @Transactional
    public void rotate(String sid, Long userId, String presentedToken, String newToken, Duration ttl) {
        AuthSession session = repository.findBySidForUpdate(sid)
                .orElseThrow(() -> new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID));
        boolean invalid = !session.getUserId().equals(userId) || session.getRevokedAt() != null
                || session.getExpiresAt().isBefore(LocalDateTime.now())
                || !constantEquals(session.getRefreshTokenHash(), hash(presentedToken));
        if (invalid) {
            if (session.getRevokedAt() == null) session.setRevokedAt(LocalDateTime.now());
            repository.save(session);
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID, "refresh token 已失效或重复使用");
        }
        session.setRefreshTokenHash(hash(newToken));
        session.setLastActiveAt(LocalDateTime.now());
        session.setExpiresAt(LocalDateTime.now().plus(ttl));
        repository.save(session);
    }

    @Transactional(readOnly = true)
    public List<AuthSessionView> list(Long userId, String currentSid) {
        return repository.findByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByLastActiveAtDesc(userId, LocalDateTime.now())
                .stream().map(s -> new AuthSessionView(s.getSid(), s.getDeviceSummary(), s.getIpAddress(),
                        s.getCreatedAt(), s.getLastActiveAt(), s.getExpiresAt(), s.getSid().equals(currentSid))).toList();
    }

    @Transactional(readOnly = true)
    public boolean isActive(String sid, Long userId) {
        if (sid == null) return false;
        return repository.findBySid(sid).filter(s -> s.getUserId().equals(userId)
                && s.getRevokedAt() == null && s.getExpiresAt().isAfter(LocalDateTime.now())).isPresent();
    }

    @Transactional
    public void revokeOne(Long userId, String sid) {
        AuthSession session = repository.findBySidForUpdate(sid)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "会话不存在"));
        if (!session.getUserId().equals(userId)) throw new BusinessException(ErrorCode.FORBIDDEN);
        if (session.getRevokedAt() == null) session.setRevokedAt(LocalDateTime.now());
        repository.save(session);
    }

    @Transactional
    public int revokeAll(Long userId) {
        return repository.revokeAll(userId, LocalDateTime.now());
    }

    public record AuthSessionView(String sid, String device, String ipAddress, LocalDateTime createdAt,
                                  LocalDateTime lastActiveAt, LocalDateTime expiresAt, boolean current) {}

    private String deviceSummary(String ua) {
        if (ua == null || ua.isBlank()) return "未知设备";
        String normalized = ua.replaceAll("[\\r\\n]", " ");
        return limit(normalized, 200);
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private boolean constantEquals(String first, String second) {
        return MessageDigest.isEqual(first.getBytes(StandardCharsets.US_ASCII), second.getBytes(StandardCharsets.US_ASCII));
    }

    private String limit(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
