package com.example.learning.admin.dto;

/**
 * 契约 5.2.4：{ newPassword }（随机8位，仅此次返回）
 */
public record PasswordResetVO(String newPassword) {
}
