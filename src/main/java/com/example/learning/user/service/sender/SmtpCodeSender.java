package com.example.learning.user.service.sender;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.user.dto.BindingChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** SMTP 真实发码（仅 app.mail.enabled=true 时装配；未接入的通道显式拒绝）。 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
public class SmtpCodeSender implements CodeSender {

    private final JavaMailSender mailSender;
    private final String from;
    private final com.example.learning.user.service.EmailDeliveryRateLimiter limiter;

    public SmtpCodeSender(JavaMailSender mailSender, @Value("${spring.mail.username}") String from,
                          com.example.learning.user.service.EmailDeliveryRateLimiter limiter) {
        this.mailSender = mailSender;
        this.from = from;
        this.limiter = limiter;
    }

    @Override
    public void send(BindingChannel channel, String target, String code) {
        send(channel, target, code, java.time.Duration.ofMinutes(10));
    }

    @Override
    public void send(BindingChannel channel, String target, String code, java.time.Duration validity) {
        if (channel != BindingChannel.EMAIL) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "当前环境未配置该验证码发送通道");
        }
        if (from == null || from.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "当前环境尚未配置发信邮箱");
        }
        limiter.consume(target);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(target);
        message.setSubject("【学习平台】邮箱验证码");
        message.setText("您的验证码是：" + code + "，" + validity.toMinutes() + " 分钟内有效。若非本人操作请忽略本邮件。");
        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("验证码邮件发送失败 errorType={}", e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "邮件发送失败，请稍后重试");
        }
    }
}
