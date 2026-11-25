package com.example.learning.assistant.service;

import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.dto.AskRequest.ContextRef;
import com.example.learning.assistant.dto.AskRequest.ContextRef.ReferenceType;
import com.example.learning.assistant.dto.AssistantReferenceOptionsVO;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * AssistantReferenceService 单元测试：验证讲义/题库引用清单章节排序、范围去重以及越权/未发布显式拒绝。
 */
@ExtendWith(MockitoExtension.class)
class AssistantReferenceServiceTest {

    private static final Long SUBJECT_ID = 1L;

    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private LearningResourceRepository resourceRepository;
    @Mock
    private LearningResourceBlockRepository blockRepository;
    @Mock
    private DocumentImportTaskRepository taskRepository;
    @Mock
    private QuestionRepository questionRepository;

    private AssistantReferenceService service;

    @BeforeEach
    void setUp() {
        service = new AssistantReferenceService(
                subjectRepository, resourceRepository, blockRepository, taskRepository, questionRepository);
    }

    @Test
    void listOptions_sortsResourcesAndNonEmptyQuestionSetsByChapterOrder() {
        Subject subject = new Subject();
        subject.setId(SUBJECT_ID);
        subject.setStatus(1);
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(subject));

        LearningResource r2 = publishedResource(2L, SUBJECT_ID, "第2章 进程管理");
        LearningResource r1 = publishedResource(1L, SUBJECT_ID, "第1章 操作系统引论");
        when(resourceRepository.findBySubjectIdAndStatusOrderByCreatedAtDesc(SUBJECT_ID, ResourceStatus.PUBLISHED))
                .thenReturn(List.of(r2, r1));
        when(blockRepository.countByResourceId(1L)).thenReturn(5L);
        when(blockRepository.countByResourceId(2L)).thenReturn(4L);

        DocumentImportTask emptySet = publishedQuestionBankTask(10L, SUBJECT_ID, 100L, "空题库");
        DocumentImportTask set2 = publishedQuestionBankTask(20L, SUBJECT_ID, 200L, "第2章习题");
        DocumentImportTask set1 = publishedQuestionBankTask(21L, SUBJECT_ID, 201L, "第1章习题");
        when(taskRepository.findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
                SUBJECT_ID, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED))
                .thenReturn(List.of(emptySet, set2, set1));
        when(questionRepository.countByStatusAndSourceStoredFileId(1, 100L)).thenReturn(0L);
        when(questionRepository.countByStatusAndSourceStoredFileId(1, 200L)).thenReturn(12L);
        when(questionRepository.countByStatusAndSourceStoredFileId(1, 201L)).thenReturn(18L);

        AssistantReferenceOptionsVO vo = service.listOptions(SUBJECT_ID);

        assertEquals(List.of("第1章 操作系统引论", "第2章 进程管理"),
                vo.resources().stream().map(AssistantReferenceOptionsVO.ResourceItem::title).toList());
        assertEquals(List.of(5L, 4L),
                vo.resources().stream().map(AssistantReferenceOptionsVO.ResourceItem::blockCount).toList());
        assertEquals(List.of("第1章习题", "第2章习题"),
                vo.questionSets().stream().map(AssistantReferenceOptionsVO.QuestionSetItem::title).toList());
        assertEquals(List.of(18L, 12L),
                vo.questionSets().stream().map(AssistantReferenceOptionsVO.QuestionSetItem::questionCount).toList());
    }

    @Test
    void listOptions_disabledSubject_throwsSubjectNotFound() {
        Subject disabled = new Subject();
        disabled.setId(SUBJECT_ID);
        disabled.setStatus(0);
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(disabled));

        assertThrows(BusinessException.class, () -> service.listOptions(SUBJECT_ID));
    }

    @Test
    void resolve_nullOrEmpty_returnsAllScope() {
        assertFalse(service.resolve(SUBJECT_ID, null, "任意问题").isScoped());
        assertFalse(service.resolve(SUBJECT_ID, List.of(), "任意问题").isScoped());
        verifyNoInteractions(resourceRepository, taskRepository);
    }

    @Test
    void resolve_validMixedRefs_deduplicatesPreservesOrderAndDetectsBroadIntent() {
        when(resourceRepository.findById(11L)).thenReturn(Optional.of(publishedResource(11L, SUBJECT_ID, "第1章 概述")));
        when(taskRepository.findById(22L))
                .thenReturn(Optional.of(publishedQuestionBankTask(22L, SUBJECT_ID, 220L, "第1章练习")));
        when(questionRepository.countByStatusAndSourceStoredFileId(1, 220L)).thenReturn(8L);

        var resolved = service.resolve(SUBJECT_ID, List.of(
                new ContextRef(ReferenceType.RESOURCE, 11L),
                new ContextRef(ReferenceType.RESOURCE, 11L),
                new ContextRef(ReferenceType.QUESTION_SET, 22L)
        ), "请帮我总结重点并出两道练习题");

        assertTrue(resolved.isScoped());
        assertEquals(List.of(11L), resolved.scope().resourceIds());
        assertEquals(List.of(22L), resolved.scope().questionSetTaskIds());
        assertTrue(resolved.scope().preferBroadCoverage());
        assertEquals(List.of("讲义《第1章 概述》", "题库《第1章练习》"), resolved.labels());
    }

    @Test
    void resolve_crossSubjectResource_throwsExplicitError() {
        LearningResource otherSubject = publishedResource(99L, 999L, "其他学科讲义");
        when(resourceRepository.findById(99L)).thenReturn(Optional.of(otherSubject));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resolve(SUBJECT_ID, List.of(new ContextRef(ReferenceType.RESOURCE, 99L)), "问答"));
        assertTrue(ex.getMessage().contains("讲义"));
    }

    @Test
    void resolve_unpublishedOrEmptyQuestionSet_throwsExplicitError() {
        DocumentImportTask task = publishedQuestionBankTask(33L, SUBJECT_ID, 330L, "空套题");
        when(taskRepository.findById(33L)).thenReturn(Optional.of(task));
        when(questionRepository.countByStatusAndSourceStoredFileId(1, 330L)).thenReturn(0L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resolve(SUBJECT_ID, List.of(new ContextRef(ReferenceType.QUESTION_SET, 33L)), "问答"));
        assertTrue(ex.getMessage().contains("暂无可用题目"));
    }

    private LearningResource publishedResource(Long id, Long subjectId, String title) {
        LearningResource r = new LearningResource();
        r.setId(id);
        r.setSubjectId(subjectId);
        r.setTitle(title);
        r.setStatus(ResourceStatus.PUBLISHED);
        r.setCreatedAt(LocalDateTime.of(2026, 11, 1, 10, 0));
        return r;
    }

    private DocumentImportTask publishedQuestionBankTask(Long id, Long subjectId, Long storedFileId, String name) {
        DocumentImportTask t = new DocumentImportTask();
        t.setId(id);
        t.setSubjectId(subjectId);
        t.setStoredFileId(storedFileId);
        t.setFileName(name);
        t.setImportType(ImportType.QUESTION_BANK);
        t.setStatus(TaskStatus.PUBLISHED);
        t.setCreatedAt(LocalDateTime.of(2026, 11, 1, 10, 0));
        return t;
    }
}
