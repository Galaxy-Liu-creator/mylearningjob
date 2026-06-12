package com.example.learning.security;

import com.example.learning.common.result.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Security 过滤器链内手写统一 Result JSON（此处不依赖 MessageConverter）。
 */
final class SecurityResponseWriter {

    private SecurityResponseWriter() {
    }

    static void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.getHttpStatus());
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = "{\"code\":" + errorCode.getCode()
                + ",\"message\":\"" + errorCode.getMessage().replace("\"", "\\\"")
                + "\",\"data\":null}";
        response.getWriter().write(body);
    }
}
