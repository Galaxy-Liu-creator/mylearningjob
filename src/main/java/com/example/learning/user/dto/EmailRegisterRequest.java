package com.example.learning.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmailRegisterRequest(
        @NotBlank(message = "请输入邮箱") @Size(max = 100, message = "邮箱最长100个字符") String email,
        @NotBlank @Pattern(regexp = "[0-9]{6}", message = "请输入6位数字验证码") String code,
        @NotBlank @Size(min = 12, max = 128, message = "密码长度须为12-128位")
        @Pattern(regexp = "^[A-Za-z0-9#&_]+$", message = "仅允许字母、数字及#&_") String password,
        @Size(max = 50, message = "昵称最长50个字符") String nickname,
        @NotBlank @Pattern(regexp = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
                message = "注册请求标识格式错误") String requestId,
        @NotBlank(message = "请输入用户名")
        @Pattern(regexp = "^[A-Za-z0-9]{4,20}$", message = "用户名须为4–20位字母或数字") String username) {
}
