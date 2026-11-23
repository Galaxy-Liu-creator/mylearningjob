package com.example.learning.subject.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建学科请求
 */
public record CreateSubjectRequest(
        @NotBlank(message = "学科名称不能为空")
        @jakarta.validation.constraints.Size(max = 50)
        String name,

        @jakarta.validation.constraints.Size(max = 500)
        String description,

        Integer sort
) {
}
