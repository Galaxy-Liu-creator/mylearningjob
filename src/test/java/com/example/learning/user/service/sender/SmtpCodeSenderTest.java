package com.example.learning.user.service.sender;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.user.dto.BindingChannel;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SmtpCodeSenderTest {
    private final com.example.learning.user.service.EmailDeliveryRateLimiter limiter =
            mock(com.example.learning.user.service.EmailDeliveryRateLimiter.class);
    @Test
    void unsupportedPhoneChannelFailsInsteadOfLoggingAProductionCode() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SmtpCodeSender sender = new SmtpCodeSender(mailSender, "noreply@example.test", limiter);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> sender.send(BindingChannel.PHONE, "13800000000", "123456"));

        assertEquals(ErrorCode.INVALID_OPERATION, exception.getErrorCode());
        verify(mailSender, never()).send(any(org.springframework.mail.SimpleMailMessage.class));
    }

    @Test
    void registrationTemplateUsesConfiguredSenderRecipientAndFiveMinuteValidity() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SmtpCodeSender sender = new SmtpCodeSender(mailSender, "sender@qq.com", limiter);
        sender.send(BindingChannel.EMAIL, "student@outlook.com", "083529", java.time.Duration.ofMinutes(5));
        var message = org.mockito.ArgumentCaptor.forClass(org.springframework.mail.SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        assertEquals("sender@qq.com", message.getValue().getFrom());
        assertEquals("student@outlook.com", message.getValue().getTo()[0]);
        org.junit.jupiter.api.Assertions.assertTrue(message.getValue().getText().contains("083529，5 分钟内有效"));
        verify(limiter).consume("student@outlook.com");
    }

    @Test
    void smtpFailureIsAnExplicitBusinessFailure() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        doThrow(new MailSendException("unavailable")).when(mailSender)
                .send(any(org.springframework.mail.SimpleMailMessage.class));
        SmtpCodeSender sender = new SmtpCodeSender(mailSender, "noreply@example.test", limiter);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> sender.send(BindingChannel.EMAIL, "user@example.test", "123456"));

        assertEquals(ErrorCode.INTERNAL_ERROR, exception.getErrorCode());
    }
}
