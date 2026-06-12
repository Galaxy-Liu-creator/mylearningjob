package com.example.learning.admin.dto;

import jakarta.validation.constraints.Size;

/**
 * 契约 5.1.9：{ name?, sort? }
 */
public record CategoryUpdateRequest(
        @Size(max = 50, message = "分类名最长50字符") String name,
        Integer sort) {
}
