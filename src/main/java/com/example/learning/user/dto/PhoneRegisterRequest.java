package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PhoneRegisterRequest(
        @NotBlank @Pattern(regexp = "1[3-9][0-9]{9}", message = "请输入有效的11位中国大陆手机号") String phone,
        @NotBlank @Pattern(regexp = "[0-9]{6}", message = "请输入6位数字验证码") String code,
        @NotBlank @Size(min = 12, max = 128) @Pattern(regexp = "[A-Za-z0-9#&_]+") String password,
        @Size(max = 50) String nickname,
        @NotBlank @Pattern(regexp = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}") String requestId,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9]{4,20}", message = "用户名须为4–20位字母或数字") String username,
        @NotBlank @Pattern(regexp = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}") String verificationId) {}
