package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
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
    private RedisVerificationCodeStore verificationCodeStore;

    @Mock
    private SecurityRateLimiter securityRateLimiter;

    private VerifyCodeService service;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(securityRateLimiter.tooManyRequests(anyString()))
                .thenReturn(new BusinessException(ErrorCode.TOO_MANY_REQUESTS));
        service = new VerifyCodeService(redisTemplate, codeSender, securityRateLimiter, verificationCodeStore);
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
    void verify_correctCode_isConsumedAtomically() {
        when(verificationCodeStore.verifyAndConsume(
                CODE_KEY, TRIES_KEY, "123456", Duration.ofMinutes(10), 5))
                .thenReturn(RedisVerificationCodeStore.VerificationResult.MATCHED);

        assertDoesNotThrow(() -> service.verify(BindingChannel.EMAIL, "a@b.com", "123456"));

        verify(verificationCodeStore).verifyAndConsume(
                CODE_KEY, TRIES_KEY, "123456", Duration.ofMinutes(10), 5);
        verify(securityRateLimiter).recordSuccess("verification_code_verify");
    }

    @Test
    void verify_expiredCode_throws40003() {
        when(verificationCodeStore.verifyAndConsume(anyString(), anyString(), anyString(), any(), anyInt()))
                .thenReturn(RedisVerificationCodeStore.VerificationResult.MISSING);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "123456"));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
    }

    @Test
    void verify_wrongCode_throws40003AndCountsInsideAtomicScript() {
        when(verificationCodeStore.verifyAndConsume(
                CODE_KEY, TRIES_KEY, "000000", Duration.ofMinutes(10), 5))
                .thenReturn(RedisVerificationCodeStore.VerificationResult.MISMATCHED);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
        verify(verificationCodeStore).verifyAndConsume(
                CODE_KEY, TRIES_KEY, "000000", Duration.ofMinutes(10), 5);
    }

    @Test
    void verify_mismatchNeverPerformsANonAtomicDeleteInTheService() {
        when(verificationCodeStore.verifyAndConsume(anyString(), anyString(), anyString(), any(), anyInt()))
                .thenReturn(RedisVerificationCodeStore.VerificationResult.MISMATCHED);

        assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        verify(redisTemplate, never()).delete(CODE_KEY);
        verify(redisTemplate, never()).delete(TRIES_KEY);
    }

    @Test
    void productionConstructorUsesAtomicStoreForWrongCode() {
        service = new VerifyCodeService(redisTemplate, codeSender, securityRateLimiter, verificationCodeStore);
        when(verificationCodeStore.verifyAndConsume(anyString(), anyString(), anyString(), any(), anyInt()))
                .thenReturn(RedisVerificationCodeStore.VerificationResult.MISMATCHED);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        assertEquals(ErrorCode.VERIFY_CODE_INVALID, ex.getErrorCode());
        verify(verificationCodeStore).verifyAndConsume(
                CODE_KEY, TRIES_KEY, "000000", Duration.ofMinutes(10), 5);
    }

    @Test
    void atomicCounterFailureIsMappedToRateLimiterUnavailable() {
        service = new VerifyCodeService(redisTemplate, codeSender, securityRateLimiter, verificationCodeStore);
        when(verificationCodeStore.verifyAndConsume(anyString(), anyString(), anyString(), any(), anyInt()))
                .thenThrow(new IllegalStateException("redis timeout"));
        when(securityRateLimiter.unavailable(eq("verification_code_verify"), any(RuntimeException.class)))
                .thenReturn(new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verify(BindingChannel.EMAIL, "a@b.com", "000000"));

        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, ex.getErrorCode());
    }
}
