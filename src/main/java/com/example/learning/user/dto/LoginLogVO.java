package com.example.learning.user.dto;

import com.example.learning.user.entity.LoginLog;

import java.time.LocalDateTime;

/** 契约 2.8：最近登录记录 */
public record LoginLogVO(Long id, String ip, String userAgent, LocalDateTime createdAt) {

    public static LoginLogVO from(LoginLog log) {
        return new LoginLogVO(log.getId(), log.getIp(), log.getUserAgent(), log.getCreatedAt());
    }
}
