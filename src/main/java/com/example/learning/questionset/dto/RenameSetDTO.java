package com.example.learning.questionset.dto;

import jakarta.validation.constraints.NotBlank;

/** admin 重命名套题请求体 */
public record RenameSetDTO(@NotBlank(message = "套题名称不能为空") String name) {
}
