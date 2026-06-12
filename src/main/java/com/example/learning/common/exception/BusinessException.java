package com.example.learning.common.exception;

import com.example.learning.common.result.ErrorCode;
import lombok.Getter;

/**
 * 业务异常：携带契约错误码，由全局异常处理器统一转为 Result。
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
