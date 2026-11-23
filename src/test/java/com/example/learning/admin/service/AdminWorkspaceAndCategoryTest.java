package com.example.learning.admin.service;

import com.example.learning.admin.dto.AdminWorkspaceVO;
import com.example.learning.admin.mapper.AdminWorkspaceMapper;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.dto.CategoryVO;
import com.example.learning.question.entity.Category;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.CategoryService;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.AuthUser;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import com.example.learning.subject.service.SubjectCatalogService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminWorkspaceAndCategoryTest {

    @Mock private AdminWorkspaceMapper mapper;
    @Mock private SubjectRepository subjectRepository;
    @Mock private CategoryService categoryService;
    @Mock private CategoryRepository categoryRepository;
    @Mock private QuestionRepository questionRepository;
    @Mock private SubjectCatalogService catalogService;
    @Mock private LearningResourceRepository resourceRepository;
    @Mock private DocumentImportTaskRepository taskRepository;

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void snapshot_aggregatesResourcesAndQuestionSetsUnderCourseAndChapters() {
        Subject os = new Subject();
        os.setId(5L);
        os.setName("操作系统");
        os.setSort(1);
        os.setStatus(1);

        Category root = new Category();
        root.setId(2L);
        root.setName("操作系统");
        root.setParentId(null);
        root.setSubjectId(5L);
        root.setSort(0);

        Category ch1 = new Category();
        ch1.setId(3L);
        ch1.setName("第一章-操作系统概述");
        ch1.setParentId(2L);
        ch1.setSubjectId(5L);
        ch1.setSort(0);

        CategoryVO ch1Vo = new CategoryVO(3L, "第一章-操作系统概述", 2L, 0, 0L, List.of());
        CategoryVO rootVo = new CategoryVO(2L, "操作系统", null, 0, 0L, List.of(ch1Vo));

        when(categoryService.tree()).thenReturn(List.of(rootVo));
        when(categoryRepository.findAllByOrderBySortAscIdAsc()).thenReturn(List.of(root, ch1));
        when(subjectRepository.findAll()).thenReturn(List.of(os));
        when(mapper.courseCategoryCounts()).thenReturn(List.of());
        when(mapper.publishedResources()).thenReturn(List.of(
                new AdminWorkspaceVO.CourseResource(1L, 5L, 3L, "第一章 操作系统概述", 17L, "2026-11-22 22:00:00")));
        when(mapper.publishedQuestionSets()).thenReturn(List.of(
                new AdminWorkspaceVO.CourseQuestionSet(10L, 5L, 3L, "第一章同步习题.pdf", 25L, "2026-11-23 09:00:00")));
        when(mapper.pendingImportCount()).thenReturn(0L);
        when(mapper.recentImports()).thenReturn(List.of());

        AdminWorkspaceService service = new AdminWorkspaceService(
                mapper, subjectRepository, categoryService, categoryRepository);

        AdminWorkspaceVO snapshot = service.snapshot();

        assertEquals(1, snapshot.courses().size());
        AdminWorkspaceVO.Course course = snapshot.courses().get(0);
        assertEquals(2L, course.rootCategoryId());
        assertEquals(1L, course.resourceCount());
        assertEquals(1L, course.questionSetCount());
        assertEquals(1, course.chapters().size());
        assertEquals(3L, course.chapters().get(0).id());
        assertEquals(1, course.resources().size());
        assertEquals("第一章 操作系统概述", course.resources().get(0).title());
        assertEquals(1, course.questionSets().size());
        assertEquals("第一章同步习题.pdf", course.questionSets().get(0).name());
        assertTrue(snapshot.unassignedCategories().isEmpty());
    }

    @Test
    void deleteCategory_blocksWhenResourcesOrQuestionSetsReferenceIt() {
        AuthUser admin = new AuthUser(1L, "admin", "ROLE_ADMIN", "jti", null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, "tok",
                        AuthorityUtils.createAuthorityList("ROLE_ADMIN")));

        Category ch = new Category();
        ch.setId(3L);
        ch.setName("第一章-操作系统概述");
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(ch));
        when(categoryRepository.existsByParentId(3L)).thenReturn(false);
        when(questionRepository.countByCategoryId(3L)).thenReturn(0L);

        AdminCategoryService service = new AdminCategoryService(
                categoryRepository, questionRepository, catalogService, resourceRepository, taskRepository);

        // 1. 有关联学习讲义时拒绝删除
        when(resourceRepository.existsByCategoryId(3L)).thenReturn(true);
        BusinessException ex1 = assertThrows(BusinessException.class, () -> service.delete(3L));
        assertEquals(ErrorCode.CONFLICT, ex1.getErrorCode());
        assertTrue(ex1.getMessage().contains("讲义"));

        // 2. 有关联已发布套题时拒绝删除
        when(resourceRepository.existsByCategoryId(3L)).thenReturn(false);
        when(taskRepository.existsByCategoryIdAndImportTypeAndStatus(
                3L, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED)).thenReturn(true);
        BusinessException ex2 = assertThrows(BusinessException.class, () -> service.delete(3L));
        assertEquals(ErrorCode.CONFLICT, ex2.getErrorCode());
        assertTrue(ex2.getMessage().contains("套题"));
        verify(categoryRepository, never()).deleteById(any());
    }
}
