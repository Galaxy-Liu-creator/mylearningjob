package com.example.learning.document.dto;

import jakarta.validation.constraints.*;

public record ReviewImportRequest(@NotNull @PositiveOrZero Long version, @Positive Long subjectId) {}
