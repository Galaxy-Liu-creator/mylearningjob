package com.example.learning.admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 契约 5.2.2：{ status: 0|1 }
 */
public record UserStatusRequest(
        @NotNull(message = "status不能为空")
        @Min(value = 0, message = "status须为0或1") @Max(value = 1, message = "status须为0或1")
        Integer status) {
}
