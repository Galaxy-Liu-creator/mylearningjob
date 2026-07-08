package com.example.learning.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * AI 助教会话重命名请求。
 */
public record SessionRenameRequest(
        @NotBlank(message = "会话名称不能为空")
        @Size(max = 50, message = "会话名称最长 50 字")
        String title
) {
}
