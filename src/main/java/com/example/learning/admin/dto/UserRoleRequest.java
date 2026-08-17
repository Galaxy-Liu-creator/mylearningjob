package com.example.learning.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 契约 5.2.3：{ role }
 */
public record UserRoleRequest(
        @NotBlank(message = "role不能为空")
        @Pattern(regexp = "^(ROLE_USER|ROLE_REVIEWER|ROLE_ADMIN)$", message = "role须为ROLE_USER、ROLE_REVIEWER或ROLE_ADMIN")
        String role) {
}
