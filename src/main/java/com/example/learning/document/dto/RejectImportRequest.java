package com.example.learning.document.dto;

import jakarta.validation.constraints.*;

public record RejectImportRequest(@NotNull @PositiveOrZero Long version, @NotBlank @Size(max=500) String reason) {}
