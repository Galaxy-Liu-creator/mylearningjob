package com.example.learning.admin.dto;

import java.time.LocalDateTime;

/**
 * 契约 5.2.1：{ id, username, nickname, email, role, status, answeredCount, createdAt }
 */
public record AdminUserVO(Long id, String username, String nickname, String email,
                          String role, Integer status, long answeredCount, LocalDateTime createdAt) {
}
