package com.example.learning.document.dto;

import com.example.learning.document.entity.ImportType;
import jakarta.validation.constraints.NotNull;

/**
 * 创建导入任务请求
 */
public record CreateImportTaskRequest(
        @jakarta.validation.constraints.NotBlank(message = "文件名不能为空")
        String fileName,

        @NotNull(message = "文件ID不能为空")
        Long storedFileId,

        @NotNull(message = "导入类型不能为空")
        ImportType importType,

        @NotNull(message = "学科ID不能为空")
        Long subjectId,

        Long categoryId
) {
}
