package com.example.learning.user.dto;

/**
 * 契约 1.3：刷新响应 { accessToken, refreshToken }（双 token 轮换）
 */
public record TokenVO(String accessToken, String refreshToken) {
}
