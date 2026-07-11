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

/** QQ SMTP 真实发码（仅 app.mail.enabled=true 时装配；手机通道无短信供应商，仍打日志） */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
public class SmtpCodeSender implements CodeSender {

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpCodeSender(JavaMailSender mailSender, @Value("${spring.mail.username}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(BindingChannel channel, String target, String code) {
        if (channel != BindingChannel.EMAIL) {
            log.info("[VERIFY] 非邮箱通道暂不支持真实发送 channel={} target={} code={}", channel, target, code);
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(target);
        message.setSubject("【学习平台】邮箱验证码");
        message.setText("您的验证码是：" + code + "，10 分钟内有效。若非本人操作请忽略本邮件。");
        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("邮件发送失败 target={}", target, e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "邮件发送失败，请稍后重试");
        }
    }
}
