package com.example.learning.admin.dto;

import com.example.learning.question.dto.CategoryVO;
import java.util.List;

/** Read-only course/category and import snapshot for the administration workspace. */
public record AdminWorkspaceVO(List<Course> courses, List<CategoryVO> unassignedCategories,
                               long pendingImportCount, List<RecentImport> recentImports) {
    public record Course(long id, String name, String description, int sort, int status,
                         long questionCount, List<CategoryVO> chapters) {}
    public record CategoryCount(long subjectId, long categoryId, long questionCount) {}
    public record RecentImport(long taskId, String fileName, Long subjectId,
                               String status, String importType, Long questionCount) {}
}
