package com.example.learning.document.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateImportPreviewRequest(
        @NotBlank @Size(max = 2_000_000) String aiResult,
        @NotNull Long version
) {
}
