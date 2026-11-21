package com.example.learning.ai.dto;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/**
 * 个人 AI 供应商支持的接入协议。
 */
public enum AiProtocol {
    OPENAI("openai", "OpenAI 兼容"),
    ANTHROPIC("anthropic", "Anthropic");

    private final String code;
    private final String displayName;

    AiProtocol(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    @JsonValue
    public String code() {
        return code;
    }

    public String displayName() {
        return displayName;
    }

    @JsonCreator
    public static AiProtocol fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择接入协议（openai 或 anthropic）");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (AiProtocol p : values()) {
            if (p.code.equals(normalized)) {
                return p;
            }
        }
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的接入协议，仅支持 openai 或 anthropic");
    }
}
