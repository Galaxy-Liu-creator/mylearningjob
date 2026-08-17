package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "用户名不能为空")
        @Pattern(regexp = "^[A-Za-z0-9]{4,20}$", message = "用户名须为4-20位字母或数字")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(min = 12, max = 128, message = "密码长度须为12-128位")
        @Pattern(regexp = "^[A-Za-z0-9#&_]+$", message = "仅允许字母、数字及特定字符#&_")
        String password,

        @Size(max = 50, message = "昵称最长50字符")
        String nickname) {
}
