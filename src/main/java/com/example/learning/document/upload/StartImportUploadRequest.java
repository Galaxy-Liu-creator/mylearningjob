package com.example.learning.document.upload;

import com.example.learning.document.entity.ImportType;
import jakarta.validation.constraints.*;

public record StartImportUploadRequest(
    @NotBlank @Pattern(regexp="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}") String requestId,
    @NotBlank @Size(max=255) String fileName,
    @Positive long sizeBytes,
    @NotNull ImportType importType,
    @Positive Long subjectId,
    @Positive Long categoryId,
    @Size(max=50) String newSubjectName,
    @Size(max=50) String newCategoryName
) {
    public StartImportUploadRequest(String requestId, String fileName, long sizeBytes, ImportType importType, Long subjectId, Long categoryId) {
        this(requestId, fileName, sizeBytes, importType, subjectId, categoryId, null, null);
    }
}
