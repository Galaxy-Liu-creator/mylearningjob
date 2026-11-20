package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record PhoneRegistrationCodeRequest(
        @NotBlank @Pattern(regexp = "1[3-9][0-9]{9}", message = "请输入有效的11位中国大陆手机号") String phone) {}
