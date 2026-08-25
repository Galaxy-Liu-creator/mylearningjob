package com.example.learning.security;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
@Slf4j
public class SecurityRateLimiter {
    private final StringRedisTemplate redis;
    private final MeterRegistry meterRegistry;

    public void assertLoginAllowed(String username, String ip) {
        assertBelow("login:account:" + digest(username.toLowerCase()), 8);
        assertBelow("login:ip:" + digest(ip), 30);
    }

    public void recordLoginFailure(String username, String ip) {
        increment("login:account:" + digest(username.toLowerCase()), Duration.ofMinutes(15));
        increment("login:ip:" + digest(ip), Duration.ofMinutes(15));
    }

    public void clearLoginFailures(String username) {
        try {
            redis.delete(key("login:account:" + digest(username.toLowerCase())));
        } catch (RuntimeException exception) {
            throw unavailable("login_clear", exception);
        }
    }

    public void consumePasswordResetRequest(String identifier, String ip) {
        incrementAndAssert("reset:account:" + digest(identifier.toLowerCase()), 3, Duration.ofHours(1));
        incrementAndAssert("reset:ip:" + digest(ip), 10, Duration.ofHours(1));
        incrementAndAssert("reset:global", 500, Duration.ofHours(1));
    }

    public void consumePasswordResetAttempt(String ip) {
        incrementAndAssert("reset:attempt:" + digest(ip), 10, Duration.ofMinutes(15));
    }

    private void assertBelow(String suffix, long limit) {
        try {
            String value = redis.opsForValue().get(key(suffix));
            if (value != null && Long.parseLong(value) >= limit) throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            throw unavailable(operationName(suffix), e);
        }
    }

    private void incrementAndAssert(String suffix, long limit, Duration ttl) {
        long value = increment(suffix, ttl);
        if (value > limit) throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
    }

    private long increment(String suffix, Duration ttl) {
        try {
            String redisKey = key(suffix);
            Long value = redis.opsForValue().increment(redisKey);
            if (value != null && value == 1L) redis.expire(redisKey, ttl);
            if (value == null) {
                throw new IllegalStateException("Redis 限流计数器返回空值");
            }
            return value;
        } catch (RuntimeException e) {
            throw unavailable(operationName(suffix), e);
        }
    }

    /** 供验证码/ticket 等同一安全边界的 Redis 调用统一转换为 503。 */
    public BusinessException unavailable(String operation, RuntimeException exception) {
        meterRegistry.counter("security.rate_limiter.unavailable", "operation", operation).increment();
        log.warn("security rate limiter unavailable operation={} errorType={}", operation,
                exception.getClass().getSimpleName());
        return new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE);
    }

    private String operationName(String suffix) {
        int separator = suffix.indexOf(':');
        return separator < 0 ? suffix : suffix.substring(0, separator);
    }

    private String key(String suffix) { return "security:rate:" + suffix; }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((value == null ? "unknown" : value).getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
