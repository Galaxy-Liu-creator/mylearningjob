package com.example.learning.ai.dto;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/**
 * 推理/思考强度档位（严格对应四档：低 / 中 / 高 / 极高）。
 */
public enum ReasoningEffort {
    LOW("low", "低", 0, 8192),
    MEDIUM("medium", "中", 2048, 10240),
    HIGH("high", "高", 6144, 14336),
    XHIGH("xhigh", "极高", 12288, 20480);

    private final String code;
    private final String label;
    private final int anthropicBudgetTokens;
    private final int anthropicMaxTokens;

    ReasoningEffort(String code, String label, int anthropicBudgetTokens, int anthropicMaxTokens) {
        this.code = code;
        this.label = label;
        this.anthropicBudgetTokens = anthropicBudgetTokens;
        this.anthropicMaxTokens = anthropicMaxTokens;
    }

    @JsonValue
    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public int anthropicBudgetTokens() {
        return anthropicBudgetTokens;
    }

    public int anthropicMaxTokens() {
        return anthropicMaxTokens;
    }

    @JsonCreator
    public static ReasoningEffort fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请指定思考强度（low/medium/high/xhigh）");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ReasoningEffort e : values()) {
            if (e.code.equals(normalized)) {
                return e;
            }
        }
        throw new BusinessException(ErrorCode.PARAM_ERROR, "思考强度仅支持 low / medium / high / xhigh");
    }

    public static ReasoningEffort fromCodeOrDefault(String raw, ReasoningEffort fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return fromCode(raw);
    }
}
