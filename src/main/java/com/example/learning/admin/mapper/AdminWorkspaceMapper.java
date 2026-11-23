package com.example.learning.admin.mapper;

import com.example.learning.admin.dto.AdminWorkspaceVO;
import org.apache.ibatis.annotations.Mapper;
import java.util.List;

@Mapper
public interface AdminWorkspaceMapper {
    List<AdminWorkspaceVO.CategoryCount> courseCategoryCounts();
    List<AdminWorkspaceVO.CourseResource> publishedResources();
    List<AdminWorkspaceVO.CourseQuestionSet> publishedQuestionSets();
    long pendingImportCount();
    List<AdminWorkspaceVO.RecentImport> recentImports();
}
