package com.example.learning.document.dto;

import jakarta.validation.constraints.*;

public record ResubmitImportRequest(@NotNull @PositiveOrZero Long version,
        @Positive Long subjectId, @Size(max=50) String newSubjectName,
        @Positive Long categoryId, @Size(max=50) String newCategoryName) {}
