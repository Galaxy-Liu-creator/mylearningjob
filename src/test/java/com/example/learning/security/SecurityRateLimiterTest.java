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
}
