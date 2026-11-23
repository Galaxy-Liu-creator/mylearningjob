package com.example.learning.common.exception;

import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.Result;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理：HTTP 状态码与业务码同步（40101→401 等）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({org.springframework.dao.OptimisticLockingFailureException.class, org.springframework.dao.PessimisticLockingFailureException.class})
    public ResponseEntity<Result<Void>> handleVersionConflict(org.springframework.dao.ConcurrencyFailureException e) {
        return ResponseEntity.status(409).body(Result.error(ErrorCode.CONFLICT.getCode(), "数据已变化，请刷新后重试"));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Void>> handleBusiness(BusinessException e) {
        ErrorCode code = e.getErrorCode();
        return ResponseEntity.status(code.getHttpStatus())
                .body(Result.error(code.getCode(), e.getMessage()));
    }

    /** 参数校验失败 → 40000，message 取第一条字段错误 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse(ErrorCode.PARAM_ERROR.getMessage());
        return ResponseEntity.status(400).body(Result.error(ErrorCode.PARAM_ERROR.getCode(), message));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolation(ConstraintViolationException e) {
        String message = e.getConstraintViolations().stream()
                .findFirst()
                .map(jakarta.validation.ConstraintViolation::getMessage)
                .orElse(ErrorCode.PARAM_ERROR.getMessage());
        return ResponseEntity.status(400).body(Result.error(ErrorCode.PARAM_ERROR.getCode(), message));
    }

    @ExceptionHandler({MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class})
    public ResponseEntity<Result<Void>> handleBadRequest(Exception e) {
        return ResponseEntity.status(400)
                .body(Result.error(ErrorCode.PARAM_ERROR.getCode(), "请求参数错误: " + e.getMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Void>> handleMaxUpload(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(400)
                .body(Result.error(ErrorCode.PARAM_ERROR.getCode(), "上传文件大小超出限制"));
    }

    /** 方法级安全（@PreAuthorize）抛出的拒绝访问 → 40300 */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Result<Void>> handleAccessDenied(AccessDeniedException e) {
        return ResponseEntity.status(403).body(Result.error(ErrorCode.FORBIDDEN));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Result<Void>> handleNoResource(NoResourceFoundException e) {
        return ResponseEntity.status(404).body(Result.error(ErrorCode.NOT_FOUND));
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Result<Void>> handleDataIntegrity(org.springframework.dao.DataIntegrityViolationException e) {
        String detail = e.getMostSpecificCause().getMessage();
        if (detail != null && detail.contains("uk_user_email")) {
            return ResponseEntity.status(409).body(Result.error(ErrorCode.CONFLICT.getCode(), "该邮箱已被使用"));
        }
        if (detail != null && detail.contains("uk_user_active_phone")) {
            return ResponseEntity.status(409).body(Result.error(ErrorCode.CONFLICT.getCode(), "该手机号已被使用"));
        }
        log.error("Database integrity failure", e);
        return ResponseEntity.status(500).body(Result.error(ErrorCode.INTERNAL_ERROR));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleOther(Exception e) {
        log.error("Unhandled exception", e);
        return ResponseEntity.status(500).body(Result.error(ErrorCode.INTERNAL_ERROR));
    }
}
