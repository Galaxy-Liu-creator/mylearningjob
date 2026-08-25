package com.example.learning.file.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 仅控制是否执行后续删除，dry-run 仍由环境配置决定。 */
public record FileCleanupControlRequest(
        @NotNull Boolean enabled,
        @NotBlank @Size(max = 500) String reason
) {
}
