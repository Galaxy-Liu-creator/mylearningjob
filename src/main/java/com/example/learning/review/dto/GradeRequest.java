package com.example.learning.review.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 复习评分请求体：{ quality: 1-5 }（5=太简单 / 4=答对 / 3=模糊 / 1=忘了或答错）。
 */
public record GradeRequest(
        @NotNull(message = "quality不能为空")
        @Min(value = 1, message = "quality最小为1")
        @Max(value = 5, message = "quality最大为5")
        Integer quality) {
}
