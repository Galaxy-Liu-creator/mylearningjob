package com.example.learning.user.dto;

/**
 * 契约 1.2：登录响应 { accessToken, refreshToken, user }
 */
public record LoginVO(String accessToken, String refreshToken, UserVO user) {
}
