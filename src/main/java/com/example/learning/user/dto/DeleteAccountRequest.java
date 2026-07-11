package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;

/** 契约 2.9：注销账号（需密码确认） */
public record DeleteAccountRequest(@NotBlank(message = "请输入密码") String password) {
}
