package com.example.learning.subject.dto;

import jakarta.validation.constraints.NotBlank;

/** 管理员绑定、替换或撤销学科封面的受控请求。 */
public record SubjectCoverRequest(
        Long storedFileId,

        @NotBlank(message = "请填写封面操作原因")
        String reason
) {
}
