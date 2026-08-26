package com.example.learning.security;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class SecurityRateLimiter {
    private final RedisRateLimitCounterStore counterStore;
    private final MeterRegistry meterRegistry;

    public void assertLoginAllowed(String username, String ip) {
        assertBelow("login:account:" + digest(username), 8, "login_read");
        assertBelow("login:ip:" + digest(ip), 30, "login_read");
    }

    public void recordLoginFailure(String username, String ip) {
        increment("login:account:" + digest(username), Duration.ofMinutes(15), "login_write");
        increment("login:ip:" + digest(ip), Duration.ofMinutes(15), "login_write");
    }

    public void clearLoginFailures(String username) {
        try {
            counterStore.delete(key("login:account:" + digest(username)));
        } catch (RuntimeException exception) {
            throw unavailable("login_clear", exception);
        }
    }

    public void consumePasswordResetRequest(String identifier, String ip) {
        incrementAndAssert("reset:account:" + digest(identifier), 3, Duration.ofHours(1), "reset_request");
        incrementAndAssert("reset:ip:" + digest(ip), 10, Duration.ofHours(1), "reset_request");
        incrementAndAssert("reset:global", 500, Duration.ofHours(1), "reset_request");
    }

    public void consumePasswordResetAttempt(String ip) {
        incrementAndAssert("reset:attempt:" + digest(ip), 10, Duration.ofMinutes(15), "reset_attempt");
    }

    private void assertBelow(String suffix, long limit, String operation) {
        try {
            String value = counterStore.get(key(suffix));
            if (value != null && Long.parseLong(value) >= limit) throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            throw unavailable(operation, e);
        }
    }

    private void incrementAndAssert(String suffix, long limit, Duration ttl, String operation) {
        long value = increment(suffix, ttl, operation);
        if (value > limit) throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
    }

    private long increment(String suffix, Duration ttl, String operation) {
        try {
            return counterStore.incrementWithTtl(key(suffix), ttl);
        } catch (RuntimeException e) {
            throw unavailable(operation, e);
        }
    }

    /** 供验证码/ticket 等同一安全边界的 Redis 调用统一转换为 503。 */
    public BusinessException unavailable(String operation, RuntimeException exception) {
        meterRegistry.counter("security.rate_limiter.unavailable", "operation", operation).increment();
        log.warn("security rate limiter unavailable operation={} errorType={}", operation,
                exception.getClass().getSimpleName());
        return new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE);
    }

    private String key(String suffix) { return "security:rate:" + suffix; }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(normalize(value).getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String normalize(String value) {
        if (value == null) {
            return "unknown";
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return normalized.isBlank() ? "unknown" : normalized;
    }
}
