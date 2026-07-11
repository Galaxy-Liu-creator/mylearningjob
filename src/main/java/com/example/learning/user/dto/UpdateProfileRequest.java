package com.example.learning.user.dto;

import jakarta.validation.constraints.Size;

/** 邮箱不在此表单：只能走验证码绑定流程变更 */
public record UpdateProfileRequest(
        @Size(max = 50, message = "昵称最长50字符") String nickname,
        @Size(max = 200, message = "简介最长200字符") String bio) {
}
