package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.RedisRateLimitCounterStore;
import com.example.learning.security.SecurityRateLimiter;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EmailDeliveryRateLimiterTest {
    @Test
    void chargesSharedAddressAndGlobalWindowsWithoutRawAddressesInRedisKeys() {
        RedisRateLimitCounterStore counters = mock(RedisRateLimitCounterStore.class);
        EmailDeliveryRateLimiter limiter = new EmailDeliveryRateLimiter(counters, mock(SecurityRateLimiter.class), 5, 10, 500);
        limiter.consume(" Student@Example.test ");
        String digest = EmailDeliveryRateLimiter.digest("student@example.test");
        verify(counters).incrementWithTtl("security:mail:address:hour:" + digest, Duration.ofHours(1));
        verify(counters).incrementWithTtl("security:mail:address:day:" + digest, Duration.ofDays(1));
        verify(counters).incrementWithTtl("security:mail:global:day", Duration.ofDays(1));
    }

    @Test
    void enforcesQuotaAndTreatsRedisOutageAsUnavailable() {
        RedisRateLimitCounterStore counters = mock(RedisRateLimitCounterStore.class);
        SecurityRateLimiter failures = mock(SecurityRateLimiter.class);
        when(failures.tooManyRequests(anyString())).thenReturn(new BusinessException(ErrorCode.TOO_MANY_REQUESTS));
        when(counters.incrementWithTtl(anyString(), any())).thenReturn(6L);
        EmailDeliveryRateLimiter limiter = new EmailDeliveryRateLimiter(counters, failures, 5, 10, 500);
        assertEquals(ErrorCode.TOO_MANY_REQUESTS,
                assertThrows(BusinessException.class, () -> limiter.consume("student@example.test")).getErrorCode());
        when(counters.incrementWithTtl(anyString(), any())).thenThrow(new IllegalStateException("Redis offline"));
        when(failures.unavailable(anyString(), any())).thenReturn(new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE));
        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE,
                assertThrows(BusinessException.class, () -> limiter.consume("student@example.test")).getErrorCode());
    }
}
