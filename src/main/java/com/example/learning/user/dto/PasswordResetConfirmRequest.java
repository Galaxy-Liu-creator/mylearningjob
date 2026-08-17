package com.example.learning.user.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PasswordResetConfirmRequest(
        @NotBlank @Size(max = 200) String ticket,
        @NotBlank @Size(min = 12, max = 128)
        @Pattern(regexp = "^[A-Za-z0-9#&_]+$", message = "仅允许字母、数字及特定字符#&_")
        String newPassword,
        @NotBlank @Size(max = 128) String confirmPassword
) {
    @AssertTrue(message = "两次输入的密码不一致")
    public boolean isPasswordConfirmed() {
        return newPassword != null && newPassword.equals(confirmPassword);
    }
}
