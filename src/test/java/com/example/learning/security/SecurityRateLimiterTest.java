package com.example.learning.security;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SecurityRateLimiterTest {

    @Test
    void loginCheckFailsClosedWhenRedisReadFails() {
        RedisRateLimitCounterStore counterStore = mock(RedisRateLimitCounterStore.class);
        when(counterStore.get(anyString())).thenThrow(new IllegalStateException("redis timeout"));

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        SecurityRateLimiter limiter = new SecurityRateLimiter(counterStore, meterRegistry);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> limiter.assertLoginAllowed("learner", "203.0.113.8"));

        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, exception.getErrorCode());
        assertEquals(1.0, meterRegistry.get("security.rate_limiter.unavailable")
                .tag("operation", "login_read").counter().count());
    }

    @Test
    void resetCounterFailsClosedWhenRedisIncrementFails() {
        RedisRateLimitCounterStore counterStore = mock(RedisRateLimitCounterStore.class);
        when(counterStore.incrementWithTtl(anyString(), any())).thenThrow(new IllegalStateException("lua failure"));

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        SecurityRateLimiter limiter = new SecurityRateLimiter(counterStore, meterRegistry);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> limiter.consumePasswordResetRequest("learner@example.test", "203.0.113.8"));

        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, exception.getErrorCode());
    }

    @Test
    void loginFailureWriteAndClearBothFailClosedWhenRedisIsUnavailable() {
        RedisRateLimitCounterStore counterStore = mock(RedisRateLimitCounterStore.class);
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        SecurityRateLimiter limiter = new SecurityRateLimiter(counterStore, meterRegistry);
        when(counterStore.incrementWithTtl(anyString(), any())).thenThrow(new IllegalStateException("connection refused"));

        BusinessException writeException = assertThrows(BusinessException.class,
                () -> limiter.recordLoginFailure("learner", "203.0.113.8"));
        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, writeException.getErrorCode());
        assertEquals(1.0, meterRegistry.get("security.rate_limiter.unavailable")
                .tag("operation", "login_write").counter().count());

        doThrow(new IllegalStateException("serialization failed")).when(counterStore).delete(anyString());
        BusinessException clearException = assertThrows(BusinessException.class,
                () -> limiter.clearLoginFailures("learner"));
        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, clearException.getErrorCode());
        assertEquals(1.0, meterRegistry.get("security.rate_limiter.unavailable")
                .tag("operation", "login_clear").counter().count());
    }

    @Test
    void resetAttemptFailsClosedWhenRedisIncrementFails() {
        RedisRateLimitCounterStore counterStore = mock(RedisRateLimitCounterStore.class);
        when(counterStore.incrementWithTtl(anyString(), any())).thenThrow(new IllegalStateException("lua failure"));

        SecurityRateLimiter limiter = new SecurityRateLimiter(counterStore, new SimpleMeterRegistry());
        BusinessException exception = assertThrows(BusinessException.class,
                () -> limiter.consumePasswordResetAttempt("203.0.113.8"));

        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, exception.getErrorCode());
    }

    @Test
    void recordsAllowedExceededUnavailableAndRecoveryOutcomes() {
        RedisRateLimitCounterStore counterStore = mock(RedisRateLimitCounterStore.class);
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        SecurityRateLimiter limiter = new SecurityRateLimiter(counterStore, meterRegistry);

        when(counterStore.get(anyString())).thenReturn(null, null, "8");
        limiter.assertLoginAllowed("learner", "203.0.113.8");
        BusinessException exceeded = assertThrows(BusinessException.class,
                () -> limiter.assertLoginAllowed("learner", "203.0.113.8"));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, exceeded.getErrorCode());

        limiter.unavailable("verification_code_send", new IllegalStateException("timeout"));
        limiter.recordSuccess("verification_code_send");

        assertEquals(2.0, outcome(meterRegistry, "login_read", "success"));
        assertEquals(1.0, outcome(meterRegistry, "login_read", "exceeded"));
        assertEquals(1.0, outcome(meterRegistry, "verification_code_send", "unavailable"));
        assertEquals(1.0, outcome(meterRegistry, "verification_code_send", "success"));
        assertEquals(1.0, outcome(meterRegistry, "verification_code_send", "recovered"));
    }

    private double outcome(SimpleMeterRegistry registry, String operation, String outcome) {
        return registry.get("security.rate_limiter.outcome")
                .tag("operation", operation).tag("outcome", outcome).counter().count();
    }
}
