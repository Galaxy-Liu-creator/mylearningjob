package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.SecurityRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SliderCaptchaServiceTest {
    @Test void redisOutageFailsClosedWithExplicitServiceUnavailable() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        SecurityRateLimiter limiter = mock(SecurityRateLimiter.class);
        @SuppressWarnings("unchecked") ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenThrow(new IllegalStateException("synthetic outage"));
        when(limiter.unavailable(anyString(), any())).thenReturn(new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE));
        var service = new SliderCaptchaService(redis, limiter, new SliderImageGenerator());
        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, assertThrows(BusinessException.class,
                () -> service.assertVerified(UUID.randomUUID().toString(), UUID.randomUUID(), "203.0.113.1")).getErrorCode());
    }
}
