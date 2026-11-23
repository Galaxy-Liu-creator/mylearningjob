package com.example.learning.document.upload;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record RetryImportUploadRequest(
    @Size(max = 255) String fileName,
    @Positive Long sizeBytes
) {}
