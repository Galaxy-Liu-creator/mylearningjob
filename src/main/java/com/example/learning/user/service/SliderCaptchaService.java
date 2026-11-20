package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.user.dto.SliderChallengeVO;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class SliderCaptchaService {
    private static final Duration TTL = Duration.ofMinutes(2);
    private static final DefaultRedisScript<Long> VERIFY = new DefaultRedisScript<>("""
            if redis.call('get', KEYS[2]) == ARGV[1] then return 1 end
            local value = redis.call('get', KEYS[1])
            if not value then return 0 end
            redis.call('del', KEYS[1])
            local binding, answer = string.match(value, '^(.*)|(%d+)$')
            if binding ~= ARGV[1] or math.abs(tonumber(answer) - tonumber(ARGV[2])) > 4 then return 0 end
            redis.call('set', KEYS[2], ARGV[1], 'EX', 120)
            return 1
            """, Long.class);
    private final StringRedisTemplate redis;
    private final SecurityRateLimiter limiter;
    private final SliderImageGenerator images;

    public SliderCaptchaService(StringRedisTemplate redis, SecurityRateLimiter limiter, SliderImageGenerator images) {
        this.redis = redis; this.limiter = limiter; this.images = images;
    }

    public SliderChallengeVO create(UUID requestId, String ip) {
        limiter.consumeSliderChallenge(ip);
        var puzzle = images.generate();
        String id = UUID.randomUUID().toString();
        try { redis.opsForValue().set(key("challenge", id), binding(requestId, ip) + "|" + puzzle.x(), TTL); }
        catch (RuntimeException e) { throw limiter.unavailable("slider_create", e); }
        return new SliderChallengeVO(id, puzzle.background(), puzzle.piece(), SliderImageGenerator.WIDTH,
                SliderImageGenerator.HEIGHT, SliderImageGenerator.PIECE, puzzle.y(), 120);
    }

    public void verify(UUID id, UUID requestId, int offset, String ip) {
        limiter.consumeSliderVerification(ip);
        Long result;
        try { result = redis.execute(VERIFY, List.of(key("challenge", id.toString()), key("verified", id.toString())),
                binding(requestId, ip), Integer.toString(offset)); }
        catch (RuntimeException e) { throw limiter.unavailable("slider_verify", e); }
        if (result == null) throw limiter.unavailable("slider_verify", new IllegalStateException("No Redis result"));
        if (result != 1) throw invalid();
    }

    public void assertVerified(String id, UUID requestId, String ip) {
        String proof;
        try { proof = redis.opsForValue().get(key("verified", id)); }
        catch (RuntimeException e) { throw limiter.unavailable("slider_read", e); }
        if (!binding(requestId, ip).equals(proof)) throw invalid();
    }

    static String key(String kind, String id) { return "registration:slider:" + kind + ":" + id; }
    private String binding(UUID requestId, String ip) {
        try {
            return requestId + ":" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((ip == null ? "unknown" : ip).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    static BusinessException invalid() {
        return new BusinessException(ErrorCode.VERIFY_CODE_INVALID, "滑块验证未通过或已过期，请重新验证");
    }
}
