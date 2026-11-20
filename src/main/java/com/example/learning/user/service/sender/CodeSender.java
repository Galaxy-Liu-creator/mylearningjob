package com.example.learning.user.service.sender;

import com.example.learning.user.dto.BindingChannel;

/** 验证码发送抽象：SMTP 真实发送 / 日志打码兜底（由 app.mail.enabled 开关二选一装配） */
public interface CodeSender {

    void send(BindingChannel channel, String target, String code);

    default void send(BindingChannel channel, String target, String code, java.time.Duration validity) {
        send(channel, target, code);
    }
}
