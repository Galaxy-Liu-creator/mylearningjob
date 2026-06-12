package com.example.learning.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 契约 5.1.8：{ name, parentId?, sort? }
 */
public record CategoryCreateRequest(
        @NotBlank(message = "分类名不能为空") @Size(max = 50, message = "分类名最长50字符") String name,
        Long parentId,
        Integer sort) {
}
