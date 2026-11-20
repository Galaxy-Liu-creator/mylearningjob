package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.RedisRateLimitCounterStore;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import com.example.learning.user.service.sender.CodeSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {
    @Mock UserRepository userRepository;
    @Mock StringRedisTemplate redis;
    @Mock RedisRateLimitCounterStore counterStore;
    @Mock ValueOperations<String, String> values;
    @Mock CodeSender codeSender;
    @Mock SecurityRateLimiter rateLimiter;
    @Mock PasswordPolicyService passwordPolicyService;
    @Mock PasswordEncoder passwordEncoder;
    @Mock SessionVersionService sessionVersionService;

    private PasswordResetService service;

    @BeforeEach
    void setUp() {
        lenient().when(redis.opsForValue()).thenReturn(values);
        service = new PasswordResetService(userRepository, redis, counterStore, codeSender, rateLimiter,
                passwordPolicyService, passwordEncoder, sessionVersionService);
    }

    @Test
    void requestSendsSixDigitCodeOnlyToVerifiedBoundEmail() {
        User user = activeUser();
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        service.request(" User@Example.com ", "127.0.0.1");

        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(codeSender).send(eq(BindingChannel.EMAIL), eq("user@example.com"), code.capture());
        assertTrue(code.getValue().matches("\\d{6}"));
        verify(values).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void smtpFailureIsReportedAndItsUndeliveredCodeIsRemoved() {
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(activeUser()));
        org.mockito.Mockito.doThrow(new BusinessException(ErrorCode.INTERNAL_ERROR, "邮件发送失败"))
                .when(codeSender).send(any(), anyString(), anyString());
        assertThrows(BusinessException.class, () -> service.request("user@example.com", "127.0.0.1"));
        verify(redis).delete("security:password-reset:code:" + sha256("user@example.com"));
    }

    @Test
    void requestKeepsUniformResponseForUnverifiedEmail() {
        User user = activeUser();
        user.setEmailVerified(false);
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        service.request("user@example.com", "127.0.0.1");

        verify(codeSender, never()).send(any(), anyString(), anyString());
    }

    @Test
    void verifyCodeReturnsShortLivedResetTicket() {
        User user = activeUser();
        when(values.get(anyString())).thenReturn(sha256("123456"));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        String ticket = service.verifyCode("user@example.com", "123456", "127.0.0.1");

        assertTrue(!ticket.isBlank());
        verify(redis, atLeastOnce()).delete(anyString());
        verify(values).set(anyString(), eq("1"), any(Duration.class));
    }

    @Test
    void confirmRejectsDifferentPasswordsOnServer() {
        assertThrows(BusinessException.class,
                () -> service.confirm("ticket", "Strong_Password#2026", "different", "127.0.0.1"));
        verify(userRepository, never()).findById(anyLong());
    }

    @Test
    void confirmConsumesTicketAndRevokesAllSessions() {
        User user = activeUser();
        when(values.get(anyString())).thenReturn("1");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(redis.execute(any(DefaultRedisScript.class), anyList())).thenReturn("1");
        when(passwordEncoder.encode("Strong_Password#2026")).thenReturn("encoded");

        service.confirm("ticket", "Strong_Password#2026", "Strong_Password#2026", "127.0.0.1");

        verify(userRepository).save(user);
        verify(sessionVersionService).revokeAll(1L);
    }

    @Test
    void wrongResetCodeUsesAtomicCounterWithTtl() {
        when(values.get(anyString())).thenReturn(sha256("123456"));
        when(counterStore.incrementWithTtl(anyString(), eq(Duration.ofMinutes(10)))).thenReturn(1L);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.verifyCode("user@example.com", "000000", "127.0.0.1"));

        assertTrue(exception.getErrorCode() == ErrorCode.VERIFY_CODE_INVALID);
        verify(counterStore).incrementWithTtl(anyString(), eq(Duration.ofMinutes(10)));
    }

    @Test
    void atomicCounterFailureFailsClosedDuringResetVerification() {
        when(values.get(anyString())).thenReturn(sha256("123456"));
        when(counterStore.incrementWithTtl(anyString(), any())).thenThrow(new IllegalStateException("redis timeout"));
        when(rateLimiter.unavailable(eq("password_reset_verify"), any(RuntimeException.class)))
                .thenReturn(new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.verifyCode("user@example.com", "000000", "127.0.0.1"));

        assertTrue(exception.getErrorCode() == ErrorCode.RATE_LIMITER_UNAVAILABLE);
    }

    private User activeUser() {
        User user = new User();
        user.setId(1L);
        user.setUsername("learner");
        user.setEmail("user@example.com");
        user.setEmailVerified(true);
        user.setStatus(1);
        user.setRole("ROLE_USER");
        return user;
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
