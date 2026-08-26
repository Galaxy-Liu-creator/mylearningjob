package com.example.learning.security.password;

import java.util.List;

/** 密码策略所需的账号关联信息，不在日志或异常中回显。 */
public record PasswordAccountContext(String username, String nickname, String email, List<String> productTerms) {

    /** 保留已有调用方的三字段构造方式。 */
    public PasswordAccountContext(String username, String nickname, String email) {
        this(username, nickname, email, List.of());
    }

    public PasswordAccountContext {
        productTerms = productTerms == null ? List.of() : List.copyOf(productTerms);
    }
}
