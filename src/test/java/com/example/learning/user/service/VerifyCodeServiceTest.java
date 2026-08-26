package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.RedisRateLimitCounterStore;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.user.dto.BindingChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** VerifyCodeService 单元测试：发送冷却 / 校验 / 错误累计作废。 */
@ExtendWith(MockitoExtension.class)
class VerifyCodeServiceTest {

    private static final String CODE_KEY = "learning:verify:code:EMAIL:a@b.com";
    private static final String COOLDOWN_KEY = "learning:verify:cooldown:EMAIL:a@b.com";
    private static final String TRIES_KEY = "learning:verify:tries:EMAIL:a@b.com";

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    @Mock
    private com.example.learning.user.service.sender.CodeSender codeSender;

    @Mock
    private RedisRateLimitCounterStore counterStore;

    @Mock
    private SecurityRateLimiter securityRateLimiter;

    private VerifyCodeService service;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        service = new VerifyCodeService(redisTemplate, codeSender, securityRateLimiter, counterStore);
    }

    // ===== 发送 =====

    @Test
    void send_writesCodeWithTtlAndCooldown() {
        when(valueOps.setIfAbsent(eq(COOLDOWN_KEY), eq("1"), eq(Duration.ofSeconds(60)))).thenReturn(true);

        service.send(BindingChannel.EMAIL, "a@b.com");

        verify(valueOps).set(eq(CODE_KEY), matches("\\d{6}"), eq(Duration.ofMinutes(10)));
        verify(redisTemplate).delete(TRIES_KEY);
        verify(codeSender).send(eq(BindingChannel.EMAIL), eq("a@b.com"), matches("\\d{6}"));
    }

    @Test
    void send_inCooldown_throws42900() {
        when(valueOps.setIfAbsent(eq(COOLDOWN_KEY), eq("1"), any(Duration.class))).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.send(BindingChannel.EMAIL, "a@b.com"));

        assertEquals(ErrorCode.TOO_MANY_REQUESTS, ex.getErrorCode());
        verify(valueOps, never()).set(anyString(), anyString(), any(Duration.class));
    }

    // ===== 校验 =====

    @Test
    void verify_correctCode_deletesKeys() {
        when(valueOps.get(CODE_KEY)).thenReturn("123456");

        assertDoesNotThrow(() -> service.verify(BindingChannel.EMAIL, "a@b.com", "123456"));

        verify(redisTemplate).delete(CODE_KEY);
        verify(redisTemplate).delete(TRIES_KEY);
    }

    @Test
    void verify_expiredCode_throws40003() {
        when(valueOps.get(CODE_KEY)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "123456"));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
    }

    @Test
    void verify_wrongCode_throws40003AndCountsTries() {
        when(valueOps.get(CODE_KEY)).thenReturn("123456");
        when(counterStore.incrementWithTtl(TRIES_KEY, Duration.ofMinutes(10))).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
        verify(redisTemplate, never()).delete(CODE_KEY);
        verify(counterStore).incrementWithTtl(TRIES_KEY, Duration.ofMinutes(10));
    }

    @Test
    void verify_fifthWrongTry_invalidatesCode() {
        when(valueOps.get(CODE_KEY)).thenReturn("123456");
        when(counterStore.incrementWithTtl(TRIES_KEY, Duration.ofMinutes(10))).thenReturn(5L);

        assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        verify(redisTemplate).delete(CODE_KEY);
        verify(redisTemplate).delete(TRIES_KEY);
    }

    @Test
    void productionConstructorUsesAtomicCounterForWrongCode() {
        service = new VerifyCodeService(redisTemplate, codeSender, securityRateLimiter, counterStore);
        when(valueOps.get(CODE_KEY)).thenReturn("123456");
        when(counterStore.incrementWithTtl(TRIES_KEY, Duration.ofMinutes(10))).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
        verify(counterStore).incrementWithTtl(TRIES_KEY, Duration.ofMinutes(10));
        verify(redisTemplate, never()).expire(anyString(), any(Duration.class));
    }

    @Test
    void atomicCounterFailureIsMappedToRateLimiterUnavailable() {
        service = new VerifyCodeService(redisTemplate, codeSender, securityRateLimiter, counterStore);
        when(valueOps.get(CODE_KEY)).thenReturn("123456");
        when(counterStore.incrementWithTtl(anyString(), any())).thenThrow(new IllegalStateException("redis timeout"));
        when(securityRateLimiter.unavailable(eq("verification_code_verify"), any(RuntimeException.class)))
                .thenReturn(new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, ex.getErrorCode());
    }
}
