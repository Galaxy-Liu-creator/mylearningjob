package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record SendVerifyCodeRequest(
        @NotNull(message = "channel 不能为空") BindingChannel channel,
        @NotBlank(message = "target 不能为空") String target) {
}
