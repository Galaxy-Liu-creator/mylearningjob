package com.example.learning.security;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SecurityRateLimiterTest {

    @Test
    void loginCheckFailsClosedWhenRedisReadFails() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> operations = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(operations);
        when(operations.get(anyString())).thenThrow(new IllegalStateException("redis timeout"));

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        SecurityRateLimiter limiter = new SecurityRateLimiter(redis, meterRegistry);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> limiter.assertLoginAllowed("learner", "203.0.113.8"));

        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, exception.getErrorCode());
        assertEquals(1.0, meterRegistry.get("security.rate_limiter.unavailable")
                .tag("operation", "login").counter().count());
    }

    @Test
    void resetCounterFailsClosedWhenRedisIncrementFails() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> operations = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(operations);
        when(operations.increment(anyString())).thenThrow(new IllegalStateException("lua failure"));

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        SecurityRateLimiter limiter = new SecurityRateLimiter(redis, meterRegistry);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> limiter.consumePasswordResetRequest("learner@example.test", "203.0.113.8"));

        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, exception.getErrorCode());
    }
}
