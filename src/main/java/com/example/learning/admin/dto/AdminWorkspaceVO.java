package com.example.learning.admin.dto;

import com.example.learning.question.dto.CategoryVO;
import java.util.List;

/** Read-only course/category and import snapshot for the administration workspace. */
public record AdminWorkspaceVO(List<Course> courses, List<CategoryVO> unassignedCategories,
                               long pendingImportCount, List<RecentImport> recentImports) {

    public record Course(long id, String name, String description, int sort, int status,
                         long questionCount, List<CategoryVO> chapters,
                         Long rootCategoryId, long resourceCount, long questionSetCount,
                         List<CourseResource> resources, List<CourseQuestionSet> questionSets) {
        public Course(long id, String name, String description, int sort, int status,
                      long questionCount, List<CategoryVO> chapters) {
            this(id, name, description, sort, status, questionCount, chapters,
                    null, 0L, 0L, List.of(), List.of());
        }
    }

    public record CategoryCount(long subjectId, long categoryId, long questionCount) {}

    public record CourseResource(long resourceId, long subjectId, Long categoryId,
                                 String title, long blockCount, String createdAt) {}

    public record CourseQuestionSet(long taskId, long subjectId, Long categoryId,
                                    String name, long questionCount, String createdAt) {}

    public record RecentImport(long taskId, String fileName, Long subjectId,
                               String status, String importType, Long questionCount) {}
}
