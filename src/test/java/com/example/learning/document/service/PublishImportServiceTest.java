package com.example.learning.document.service;

import com.example.learning.ai.dto.QuestionBankExtractionResult;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.resource.service.LearningResourceService;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * PublishImportService 纯 Mockito 单元测试（不启动 Spring 上下文）。
 * 经由 publishTask 的 QUESTION_BANK 分支覆盖私有方法 publishQuestions / resolveCategoryId。
 * aiResult 字段使用真实 ObjectMapper 序列化 DTO 构造。
 */
@ExtendWith(MockitoExtension.class)
class PublishImportServiceTest {

    private static final Long TASK_ID = 1L;

    @Mock
    private DocumentImportService importService;

    @Mock
    private LearningResourceService resourceService;

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private QuestionOptionRepository optionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private SubjectRepository subjectRepository;

    @Mock
    private StoredFileService storedFileService;

    /** 真实 ObjectMapper：直接传入构造器，保证 aiResult 的序列化/反序列化走真实 Jackson 逻辑 */
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private ImportTargetService targets;
    @Mock private com.example.learning.document.repository.DocumentImportTaskRepository tasks;
    private PublishImportService publishImportService;

    @BeforeEach
    void setUp() {
        publishImportService = new PublishImportService(
                importService, resourceService, questionRepository,
                optionRepository, categoryRepository, subjectRepository, objectMapper, storedFileService, targets, tasks);
    }

    // ---------- 工具方法 ----------

    private DocumentImportTask buildQuestionBankTask(Long categoryId, Long subjectId, String aiResult) {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(TASK_ID);
        task.setFileName("题库.pdf");
        task.setStoredFileId(88L);
        task.setImportType(ImportType.QUESTION_BANK);
        task.setCategoryId(categoryId);
        task.setSubjectId(subjectId);
        task.setAiResult(aiResult);
        task.setStatus(TaskStatus.REVIEWING);
        return task;
    }

    private QuestionBankExtractionResult.QuestionDraft draft(String type, String content, String answer) {
        QuestionBankExtractionResult.QuestionDraft draft = new QuestionBankExtractionResult.QuestionDraft();
        draft.setType(type);
        draft.setContent(content);
        draft.setAnswer(answer);
        return draft;
    }

    private String aiResultJson(String chapterName, QuestionBankExtractionResult.QuestionDraft... drafts)
            throws Exception {
        QuestionBankExtractionResult.Chapter chapter = new QuestionBankExtractionResult.Chapter();
        chapter.setName(chapterName);
        chapter.setQuestions(List.of(drafts));

        QuestionBankExtractionResult result = new QuestionBankExtractionResult();
        result.setSubject("数据结构");
        result.setChapters(List.of(chapter));
        return new ObjectMapper().writeValueAsString(result);
    }

    /** questionRepository.save 返回带 id 的实体（模拟 JPA 主键回填，供选项保存使用） */
    private void stubQuestionSaveAssignsId() {
        AtomicLong idGen = new AtomicLong(1000);
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> {
            Question q = inv.getArgument(0);
            q.setId(idGen.getAndIncrement());
            return q;
        });
    }

    // ---------- 分类解析 ----------

    @Test
    void publishTask_taskHasCategoryId_questionAttachedDirectly_noCategoryCreated() throws Exception {
        QuestionBankExtractionResult.QuestionDraft single = draft("SINGLE", "1+1=?", "A");
        single.setOptions(List.of(
                new QuestionBankExtractionResult.Option("A", "2"),
                new QuestionBankExtractionResult.Option("B", "3")));
        DocumentImportTask task = buildQuestionBankTask(42L, 5L, aiResultJson("第一章", single));

        when(tasks.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        stubQuestionSaveAssignsId();

        publishImportService.publishTask(TASK_ID, 99L, true);

        ArgumentCaptor<Question> questionCaptor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(questionCaptor.capture());
        Question saved = questionCaptor.getValue();
        assertEquals(42L, saved.getCategoryId());
        assertEquals(QuestionType.SINGLE, saved.getType());
        assertEquals("A", saved.getAnswer());
        assertEquals(3, saved.getDifficulty(), "difficulty 为空时默认 3");
        assertEquals("stored-file:88", saved.getSourceFileUrl());
        assertEquals(88L, saved.getSourceStoredFileId());

        // 已指定 categoryId：不应触碰学科/分类仓库
        verifyNoInteractions(categoryRepository, subjectRepository);

        // 选项随题目保存
        ArgumentCaptor<QuestionOption> optionCaptor = ArgumentCaptor.forClass(QuestionOption.class);
        verify(optionRepository, times(2)).save(optionCaptor.capture());
        assertEquals(1000L, optionCaptor.getAllValues().get(0).getQuestionId());
        assertEquals("A", optionCaptor.getAllValues().get(0).getLabel());

        verify(importService).markAsPublished(TASK_ID, 99L);
    }

    @Test
    void publishTask_noCategoryId_createsSubjectParentAndChapterChildCategory() throws Exception {
        DocumentImportTask task = buildQuestionBankTask(null, 5L,
                aiResultJson("第一章 绪论", draft("SINGLE", "栈是先进先出吗？", "B")));

        when(tasks.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        stubQuestionSaveAssignsId();

        Subject subject = new Subject();
        subject.setId(5L);
        subject.setName("数据结构");
        when(subjectRepository.findById(5L)).thenReturn(Optional.of(subject));

        // 顶级分类与子分类都不存在 → 走创建分支
        when(categoryRepository.findFirstByNameAndParentIdIsNull("数据结构")).thenReturn(Optional.empty());
        when(categoryRepository.findChildForUpdate(eq("第一章 绪论"), eq(100L))).thenReturn(Optional.empty());
        AtomicLong categoryIdGen = new AtomicLong(100);
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> {
            Category c = inv.getArgument(0);
            c.setId(categoryIdGen.getAndIncrement());
            return c;
        });

        publishImportService.publishTask(TASK_ID, 99L, true);

        // 验证两次分类创建：先顶级（学科名，parentId=null），再子级（章节名，parentId=父id）
        ArgumentCaptor<Category> categoryCaptor = ArgumentCaptor.forClass(Category.class);
        verify(categoryRepository, times(2)).save(categoryCaptor.capture());
        Category parent = categoryCaptor.getAllValues().get(0);
        Category child = categoryCaptor.getAllValues().get(1);
        assertEquals("数据结构", parent.getName());
        assertNull(parent.getParentId());
        assertEquals("第一章 绪论", child.getName());
        assertEquals(100L, child.getParentId());

        // 题目挂在子分类上
        ArgumentCaptor<Question> questionCaptor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(questionCaptor.capture());
        assertEquals(101L, questionCaptor.getValue().getCategoryId());

        verify(importService).markAsPublished(TASK_ID, 99L);
    }

    @Test
    void publishTask_noCategoryId_existingCategoriesReused_noSave() throws Exception {
        DocumentImportTask task = buildQuestionBankTask(null, 5L,
                aiResultJson("第二章 线性表", draft("JUDGE", "链表支持随机访问。", "B")));

        when(tasks.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        stubQuestionSaveAssignsId();

        Subject subject = new Subject();
        subject.setId(5L);
        subject.setName("数据结构");
        when(subjectRepository.findById(5L)).thenReturn(Optional.of(subject));

        Category existingParent = new Category();
        existingParent.setId(200L);
        existingParent.setName("数据结构");
        Category existingChild = new Category();
        existingChild.setId(201L);
        existingChild.setName("第二章 线性表");
        existingChild.setParentId(200L);
        when(categoryRepository.findFirstByNameAndParentIdIsNull("数据结构"))
                .thenReturn(Optional.of(existingParent));
        when(categoryRepository.findChildForUpdate("第二章 线性表", 200L))
                .thenReturn(Optional.of(existingChild));

        publishImportService.publishTask(TASK_ID, 99L, true);

        verify(categoryRepository, never()).save(any(Category.class));

        ArgumentCaptor<Question> questionCaptor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(questionCaptor.capture());
        assertEquals(201L, questionCaptor.getValue().getCategoryId());
    }

    // ---------- 答案字段处理 ----------

    @Test
    void publishTask_essayQuestion_answerStoredInReferenceAnswer_answerColumnNull() throws Exception {
        String longAnswer = "参考答案：".repeat(80); // 长文本参考答案
        DocumentImportTask task = buildQuestionBankTask(42L, null,
                aiResultJson("第三章", draft("ESSAY", "简述快速排序的原理。", longAnswer)));

        when(tasks.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        stubQuestionSaveAssignsId();

        publishImportService.publishTask(TASK_ID, 99L, true);

        ArgumentCaptor<Question> captor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(captor.capture());
        Question saved = captor.getValue();
        assertEquals(QuestionType.ESSAY, saved.getType());
        assertEquals(longAnswer, saved.getReferenceAnswer());
        assertNull(saved.getAnswer(), "ESSAY 题 answer 列应置空");
    }

    @Test
    void publishTask_objectiveAnswerOver255Chars_failsWithoutTruncation() throws Exception {
        String longAnswer = "A".repeat(300);
        DocumentImportTask task = buildQuestionBankTask(42L, null,
                aiResultJson("第四章", draft("SINGLE", "超长答案题", longAnswer)));

        when(tasks.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> publishImportService.publishTask(TASK_ID, 99L, true));

        assertEquals(ErrorCode.PUBLISH_FAILED, exception.getErrorCode());
        verify(questionRepository, never()).save(any());
        verify(importService, never()).markAsPublished(any(), any());
    }

    // ---------- 容错与前置校验 ----------

    @Test
    void publishTask_unknownQuestionType_failsTheWholePublication() throws Exception {
        DocumentImportTask task = buildQuestionBankTask(42L, null, aiResultJson("第五章",
                draft("UNKNOWN", "非法题型的题目", "A"),
                draft("SINGLE", "合法的单选题", "B")));

        when(tasks.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> publishImportService.publishTask(TASK_ID, 99L, true));

        assertEquals(ErrorCode.PUBLISH_FAILED, exception.getErrorCode());
        verify(questionRepository, never()).save(any());
        verify(importService, never()).markAsPublished(any(), any());
    }

    @Test
    void publishTask_aiResultNull_throwsBusinessException() {
        DocumentImportTask task = buildQuestionBankTask(42L, null, null);
        when(tasks.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> publishImportService.publishTask(TASK_ID, 99L, true));
        assertEquals(ErrorCode.DATA_NOT_READY, ex.getErrorCode());

        verify(importService, never()).markAsPublished(any(), any());
        verifyNoInteractions(questionRepository, optionRepository, categoryRepository,
                subjectRepository, resourceService);
    }

    @Test
    void publishTask_alreadyPublished_returnsWithoutWritingOutputs() throws Exception {
        DocumentImportTask task = buildQuestionBankTask(42L, null,
                aiResultJson("第一章", draft("SINGLE", "测试题", "A")));
        task.setStatus(TaskStatus.PUBLISHED);
        when(tasks.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));

        assertDoesNotThrow(() -> publishImportService.publishTask(TASK_ID, 99L, true));
        verify(importService, never()).markAsPublished(any(), any());
        verifyNoInteractions(questionRepository, optionRepository, resourceService);
    }
}
