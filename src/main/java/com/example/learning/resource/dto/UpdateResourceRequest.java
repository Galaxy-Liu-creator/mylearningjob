package com.example.learning.resource.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 编辑学习资源请求体（标题必填，摘要可空）
 */
public record UpdateResourceRequest(
        @NotBlank(message = "资源标题不能为空")
        @Size(max = 255, message = "资源标题过长")
        String title,
        @Size(max = 2000, message = "资源摘要过长")
        String summary
) {
}
