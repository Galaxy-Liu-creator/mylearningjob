package com.example.learning.common.result;

import lombok.Getter;

/**
 * 错误码枚举 — 与 API 契约 0.2 节完全一致。
 */
@Getter
public enum ErrorCode {

    SUCCESS(200, 200, "ok"),
    /** 参数校验失败 */
    PARAM_ERROR(40000, 400, "参数校验失败"),
    /** 未登录 / token 缺失无效 */
    UNAUTHORIZED(40100, 401, "未登录或登录已失效"),
    /** accessToken 过期 */
    TOKEN_EXPIRED(40101, 401, "登录凭证已过期"),
    /** refreshToken 过期/已注销 */
    REFRESH_TOKEN_INVALID(40102, 401, "刷新凭证已失效，请重新登录"),
    /** 无权限 */
    FORBIDDEN(40300, 403, "无权限访问"),
    /** 资源不存在 */
    NOT_FOUND(40400, 404, "资源不存在"),
    /** 冲突（用户名已存在等） */
    CONFLICT(40900, 409, "资源冲突"),
    /** 服务器内部错误 */
    INTERNAL_ERROR(50000, 500, "服务器内部错误");

    private final int code;
    private final int httpStatus;
    private final String message;

    ErrorCode(int code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }
}
