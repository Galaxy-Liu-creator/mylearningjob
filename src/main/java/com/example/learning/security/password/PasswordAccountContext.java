package com.example.learning.security.password;

/** 密码策略所需的账号关联信息，不在日志或异常中回显。 */
public record PasswordAccountContext(String username, String nickname, String email) {
}
