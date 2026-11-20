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
    /** 首次或安全重置后必须先修改密码 */
    MUST_CHANGE_PASSWORD(40301, 403, "必须先修改初始密码"),
    /** 无权限 */
    FORBIDDEN(40300, 403, "无权限访问"),
    /** 资源不存在 */
    NOT_FOUND(40400, 404, "资源不存在"),
    /** 冲突（用户名已存在等） */
    CONFLICT(40900, 409, "资源冲突"),
    /** 服务器内部错误 */
    INTERNAL_ERROR(50000, 500, "服务器内部错误"),

    /** 导入相关错误 */
    TASK_NOT_FOUND(40401, 404, "导入任务不存在"),
    IMPORT_TASK_ARCHIVED(40901, 409, "导入任务已归档"),
    PARSE_FAILED(50001, 500, "文档解析失败"),
    AI_EXTRACT_FAILED(50002, 500, "AI抽取失败"),
    PUBLISH_FAILED(50003, 500, "发布失败"),

    /** 资源相关错误 */
    RESOURCE_NOT_FOUND(40402, 404, "学习资源不存在"),
    SUBJECT_NOT_FOUND(40403, 404, "学科不存在"),
    QUESTION_NOT_FOUND(40404, 404, "题目不存在"),

    /** 业务逻辑错误 */
    INVALID_OPERATION(40001, 400, "操作无效"),
    DATA_NOT_READY(40002, 400, "数据未就绪"),

    /** 密码策略 */
    PASSWORD_TOO_SHORT(40010, 400, "密码至少需要12个字符"),
    PASSWORD_TOO_LONG(40011, 400, "密码不能超过128个字符"),
    PASSWORD_INVALID_CHARACTERS(40012, 400, "密码包含不允许的字符"),
    PASSWORD_TOO_WEAK(40013, 400, "密码较容易被猜到，请更换"),
    PASSWORD_TOO_COMMON(40014, 400, "该密码过于常见，请更换"),
    PASSWORD_COMPROMISED(40015, 400, "该密码曾出现在公开泄露数据中，请勿继续使用"),
    PASSWORD_CONTAINS_ACCOUNT_INFO(40016, 400, "密码与账号信息过于相似，请更换"),
    PASSWORD_CHECK_TEMPORARILY_UNAVAILABLE(40017, 503, "密码安全检查暂时不可用，请稍后再试"),

    /** 账号绑定 */
    VERIFY_CODE_INVALID(40003, 400, "验证码错误或已失效"),
    TOO_MANY_REQUESTS(42900, 429, "发送过于频繁，请稍后再试"),
    /** 安全限流或验证码状态依赖不可用；与用户超限 429 明确区分。 */
    RATE_LIMITER_UNAVAILABLE(50301, 503, "安全校验服务暂时不可用，请稍后再试"),
    SMS_UNAVAILABLE(50302, 503, "短信认证服务暂时不可用，请稍后再试");

    private final int code;
    private final int httpStatus;
    private final String message;

    ErrorCode(int code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }
}
