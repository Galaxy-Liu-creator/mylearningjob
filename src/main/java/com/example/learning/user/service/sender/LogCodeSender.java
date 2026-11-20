package com.example.learning.user.service.sender;

import com.example.learning.user.dto.BindingChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;

/** 未配置邮箱时的兜底：验证码打印到后端日志（演示环境） */
@Slf4j
@Component
@Profile("!prod")
@ConditionalOnProperty(name = "app.mail.enabled", havingValue = "false", matchIfMissing = true)
public class LogCodeSender implements CodeSender {

    @Override
    public void send(BindingChannel channel, String target, String code, java.time.Duration validity) {
        throw new com.example.learning.common.exception.BusinessException(
                com.example.learning.common.result.ErrorCode.INVALID_OPERATION,
                "邮箱注册需要配置真实SMTP发信服务");
    }

    @Override
    public void send(BindingChannel channel, String target, String code) {
        log.info("[MOCK-VERIFY] channel={} target={} code={}", channel, target, code);
    }
}
