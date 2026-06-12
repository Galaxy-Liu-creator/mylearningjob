package com.example.learning.document.dto;

import com.example.learning.document.entity.ImportType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 创建导入任务请求
 */
public record CreateImportTaskRequest(
        @NotBlank(message = "文件名不能为空")
        String fileName,

        @NotBlank(message = "文件URL不能为空")
        String fileUrl,

        @NotNull(message = "导入类型不能为空")
        ImportType importType,

        @NotNull(message = "学科ID不能为空")
        Long subjectId,

        Long categoryId
) {
}
