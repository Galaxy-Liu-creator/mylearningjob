package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegistrationCodeRequest(
        @NotBlank(message = "请输入邮箱") @Size(max = 100, message = "邮箱最长100个字符") String email) {
}
