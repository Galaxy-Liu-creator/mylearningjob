package com.example.learning.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SaveAiProviderRequest(
        @NotBlank(message = "请填写供应商名称")
        @Size(max = 80, message = "供应商名称不能超过 80 字符")
        String name,

        @NotBlank(message = "请选择接入协议")
        String protocol,

        @NotBlank(message = "请填写 Base URL")
        @Size(max = 500, message = "Base URL 不能超过 500 字符")
        String baseUrl,

        @Size(max = 512, message = "API Key 过长")
        String apiKey,

        @NotEmpty(message = "请至少添加一个模型 ID")
        @Size(max = 50, message = "单个供应商最多配置 50 个模型")
        List<String> models,

        Boolean enabled
) {
}
