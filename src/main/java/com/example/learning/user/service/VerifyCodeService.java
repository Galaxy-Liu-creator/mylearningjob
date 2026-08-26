package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.RedisRateLimitCounterStore;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.user.dto.BindingChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

/**
 * 账号绑定验证码服务。发送渠道由 CodeSender 决定：SMTP 真实发码或日志打码兜底。
 * Redis 键：learning:verify:code|cooldown|tries:{channel}:{target}
 */
@Slf4j
@Service
public class VerifyCodeService {

    static final Duration CODE_TTL = Duration.ofMinutes(10);
    static final Duration COOLDOWN_TTL = Duration.ofSeconds(60);
    static final int MAX_TRIES = 5;

    private static final String CODE_KEY = "learning:verify:code:%s:%s";
    private static final String COOLDOWN_KEY = "learning:verify:cooldown:%s:%s";
    private static final String TRIES_KEY = "learning:verify:tries:%s:%s";

    private final StringRedisTemplate redisTemplate;
    private final com.example.learning.user.service.sender.CodeSender codeSender;
    private final SecurityRateLimiter securityRateLimiter;
    private final RedisRateLimitCounterStore counterStore;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public VerifyCodeService(StringRedisTemplate redisTemplate,
                             com.example.learning.user.service.sender.CodeSender codeSender,
                             SecurityRateLimiter securityRateLimiter,
                             RedisRateLimitCounterStore counterStore) {
        this.redisTemplate = redisTemplate;
        this.codeSender = codeSender;
        this.securityRateLimiter = securityRateLimiter;
        this.counterStore = counterStore;
    }

    /** 发送验证码：60s 冷却（setIfAbsent 原子占位），重置错误计数 */
    public void send(BindingChannel channel, String target) {
        Boolean acquired;
        try {
            acquired = redisTemplate.opsForValue()
                    .setIfAbsent(COOLDOWN_KEY.formatted(channel, target), "1", COOLDOWN_TTL);
        } catch (RuntimeException exception) {
            throw redisUnavailable("verification_code_send", exception);
        }
        if (!Boolean.TRUE.equals(acquired)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
        String code = "%06d".formatted(random.nextInt(1_000_000));
        try {
            redisTemplate.opsForValue().set(CODE_KEY.formatted(channel, target), code, CODE_TTL);
            redisTemplate.delete(TRIES_KEY.formatted(channel, target));
        } catch (RuntimeException exception) {
            throw redisUnavailable("verification_code_send", exception);
        }
        codeSender.send(channel, target, code);
    }

    /** 校验验证码：错误累计 ≥5 次作废该码；成功后立即删除（一次性） */
    public void verify(BindingChannel channel, String target, String code) {
        String codeKey = CODE_KEY.formatted(channel, target);
        String triesKey = TRIES_KEY.formatted(channel, target);
        String stored;
        try {
            stored = redisTemplate.opsForValue().get(codeKey);
        } catch (RuntimeException exception) {
            throw redisUnavailable("verification_code_verify", exception);
        }
        if (stored == null || !stored.equals(code)) {
            if (stored != null) {
                try {
                    long tries = incrementTries(triesKey);
                    if (tries >= MAX_TRIES) {
                        redisTemplate.delete(codeKey);
                        redisTemplate.delete(triesKey);
                    }
                } catch (RuntimeException exception) {
                    throw redisUnavailable("verification_code_verify", exception);
                }
            }
            throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID);
        }
        try {
            redisTemplate.delete(codeKey);
            redisTemplate.delete(triesKey);
        } catch (RuntimeException exception) {
            throw redisUnavailable("verification_code_verify", exception);
        }
    }

    private BusinessException redisUnavailable(String operation, RuntimeException exception) {
        if (securityRateLimiter != null) {
            return securityRateLimiter.unavailable(operation, exception);
        }
        log.warn("verification-code Redis unavailable operation={} errorType={}", operation,
                exception.getClass().getSimpleName());
        return new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE);
    }

    /** 通过 Lua 原子自增并补足 TTL，避免 Redis 在 INCR 与 EXPIRE 之间故障时留下永久计数键。 */
    private long incrementTries(String triesKey) {
        return counterStore.incrementWithTtl(triesKey, CODE_TTL);
    }
}
