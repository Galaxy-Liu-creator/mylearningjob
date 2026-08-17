package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "旧密码不能为空") String oldPassword,
        @NotBlank(message = "新密码不能为空")
        @Size(min = 12, max = 128, message = "新密码长度须为12-128位")
        @Pattern(regexp = "^[A-Za-z0-9#&_]+$", message = "仅允许字母、数字及特定字符#&_")
        String newPassword) {
}
