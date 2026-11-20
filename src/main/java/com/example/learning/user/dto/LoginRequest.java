package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "请输入用户名、邮箱或手机号") String username,
        @NotBlank(message = "密码不能为空") String password) {
}
