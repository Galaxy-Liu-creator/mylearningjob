package com.example.learning.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @Size(max = 50, message = "昵称最长50字符") String nickname,
        @Email(message = "邮箱格式不正确") @Size(max = 100, message = "邮箱最长100字符") String email) {
}
