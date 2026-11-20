package com.example.learning.user.service;

import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.service.sender.CodeSender;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RegistrationCodeStoreTest {
    @Test
    @SuppressWarnings("unchecked")
    void sendsSixDigitsWithFiveMinuteTemplateAndStoresOnlySignedVerificationData() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        CodeSender sender = mock(CodeSender.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), eq(Duration.ofSeconds(60)))).thenReturn(true);
        RegistrationCodeStore store = new RegistrationCodeStore(redis, sender, mock(SecurityRateLimiter.class),
                "synthetic-only-registration-signing-secret");
        store.send("student@example.test");
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(BindingChannel.EMAIL), eq("student@example.test"), code.capture(), eq(Duration.ofMinutes(5)));
        assertTrue(code.getValue().matches("[0-9]{6}"));
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(values).set(eq(RegistrationCodeStore.codeKey("student@example.test")), value.capture(), eq(Duration.ofMinutes(5)));
        assertTrue(value.getValue().matches("[0-9a-f-]{36}:[0-9a-f]{64}"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void smtpFailureClearsOnlyItsOwnChallengeAndIsReported() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        CodeSender sender = mock(CodeSender.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(redis.execute(any(DefaultRedisScript.class), anyList(), any(), any())).thenReturn(1L);
        doThrow(new IllegalStateException("SMTP unavailable")).when(sender).send(any(), anyString(), anyString(), any());
        RegistrationCodeStore store = new RegistrationCodeStore(redis, sender, mock(SecurityRateLimiter.class),
                "synthetic-only-registration-signing-secret");
        assertThrows(IllegalStateException.class, () -> store.send("student@example.test"));
        verify(redis).execute(any(DefaultRedisScript.class), anyList(), anyString(), eq("delivery-failed"));
    }
}
