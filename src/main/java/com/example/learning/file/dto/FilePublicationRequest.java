package com.example.learning.file.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 管理员发布或撤销图片时必须说明业务关联与原因。 */
public record FilePublicationRequest(
        @NotNull Boolean published,
        @NotBlank @Size(max = 80) String referenceType,
        @NotNull @Positive Long referenceId,
        @NotBlank @Size(max = 500) String reason
) {
}
