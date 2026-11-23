package com.example.learning.document.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.ai.dto.QuestionBankExtractionResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.service.FileStorage;
import com.example.learning.file.service.StoredFileService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * DocumentImportService 分块抽取与异步触发前置校验的单元测试。
 */
@ExtendWith(MockitoExtension.class)
class DocumentImportServiceChunkTest {

    private static final Long TASK_ID = 1L;
    private static final String SUBJECT = "计算机网络";

    @Mock
    private DocumentImportTaskRepository taskRepository;

    @Mock
    private DocumentChunkRepository chunkRepository;

    @Mock
    private DocumentParserService parserService;

    @Mock
    private AiExtractionService aiExtractionService;

    @Mock
    private StoredFileService storedFileService;

    @Mock
    private FileStorage fileStorage;

    @Mock
    private ImportTaskAuditService auditService;

    private DocumentImportService service;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        // 同步执行器：分块并行逻辑退化为顺序执行，保证 Mockito 桩按序命中
        service = new DocumentImportService(taskRepository, chunkRepository,
                parserService, aiExtractionService, objectMapper, Runnable::run,
                storedFileService, fileStorage, auditService);
    }

    private DocumentImportTask task(ImportType type, String text) {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(TASK_ID);
        task.setFileName("网络真题.pdf");
        task.setImportType(type);
        task.setStatus(TaskStatus.AI_EXTRACTING);
        task.setExtractedText(text);
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));
        return task;
    }

    private QuestionBankExtractionResult bankResult(String chapterName, String questionContent) {
        QuestionBankExtractionResult.QuestionDraft draft = new QuestionBankExtractionResult.QuestionDraft(
                "SINGLE", questionContent, List.of(), "A", "解析", 1, List.of("知识点"), 1);
        QuestionBankExtractionResult.Chapter chapter = new QuestionBankExtractionResult.Chapter(
                chapterName, new java.util.ArrayList<>(List.of("知识点")), new java.util.ArrayList<>(List.of(draft)));
        return new QuestionBankExtractionResult(SUBJECT, new java.util.ArrayList<>(List.of(chapter)));
    }

    // ---- 短文本：仍走单次 AI 抽取，但同步落库 document_chunk 消除短文档 RAG 检索盲区 ----

    @Test
    void shortText_singleShot_persistsChunksWithoutSplittingAiCalls() {
        String text = "短文本题目内容";
        task(ImportType.QUESTION_BANK, text);
        when(aiExtractionService.extractQuestions(text, SUBJECT))
                .thenReturn(bankResult("第一章", "题目1"));

        service.aiExtract(TASK_ID, SUBJECT);

        verify(aiExtractionService, times(1)).extractQuestions(text, SUBJECT);
        verify(chunkRepository).deleteByTaskId(TASK_ID);
        verify(chunkRepository, times(1)).save(argThat(chunk ->
                TASK_ID.equals(chunk.getTaskId()) && text.equals(chunk.getContent()) && chunk.getChunkIndex() == 0));
    }

    // ---- 长文本：分块落库、逐块抽取、按章节合并 ----

    @Test
    void longText_chunked_persistsChunksAndMergesByChapter() {
        String text = ("第一段内容。\n").repeat(3000); // 远超 SINGLE_SHOT_LIMIT
        DocumentImportTask task = task(ImportType.QUESTION_BANK, text);
        when(aiExtractionService.extractQuestions(anyString(), eq(SUBJECT)))
                .thenReturn(bankResult("第一章", "题目A"))
                .thenReturn(bankResult("第一章", "题目B"))
                .thenReturn(bankResult("第二章", "题目C"));

        service.aiExtract(TASK_ID, SUBJECT);

        // 分块落库：先清旧再存新
        verify(chunkRepository).deleteByTaskId(TASK_ID);
        verify(chunkRepository, atLeast(2)).save(any());
        // 逐块抽取
        verify(aiExtractionService, atLeast(2)).extractQuestions(anyString(), eq(SUBJECT));
        // 状态推进 + 合并结果
        assertEquals(TaskStatus.REVIEWING, task.getStatus());
        assertNotNull(task.getAiResult());
        assertTrue(task.getAiResult().contains("题目A"));
        assertTrue(task.getAiResult().contains("题目B"));
    }

    @Test
    void longText_partialChunkFailure_stillSucceeds() {
        String text = ("段落内容。\n").repeat(3000);
        DocumentImportTask task = task(ImportType.QUESTION_BANK, text);
        when(aiExtractionService.extractQuestions(anyString(), eq(SUBJECT)))
                .thenReturn(bankResult("第一章", "题目A"))
                .thenThrow(new RuntimeException("中转站超时"))
                .thenReturn(bankResult("第二章", "题目C"));

        service.aiExtract(TASK_ID, SUBJECT);

        assertEquals(TaskStatus.REVIEWING, task.getStatus());
        assertTrue(task.getAiResult().contains("题目A"));
    }

    @Test
    void longText_allChunksFail_marksFailed() {
        String text = ("段落内容。\n").repeat(3000);
        DocumentImportTask task = task(ImportType.QUESTION_BANK, text);
        when(aiExtractionService.extractQuestions(anyString(), eq(SUBJECT)))
                .thenThrow(new RuntimeException("中转站超时"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.aiExtract(TASK_ID, SUBJECT));

        assertEquals(ErrorCode.AI_EXTRACT_FAILED, ex.getErrorCode());
        assertEquals(TaskStatus.FAILED, task.getStatus());
        assertNotNull(task.getErrorMessage());
    }

    // ---- 并行性回归：所有分块必须先全部提交再收集结果 ----

    @Test
    void longText_chunksRunConcurrently() {
        String text = ("段落内容。\n").repeat(2600); // 约 15600 字符 → 恰好 2 块
        DocumentImportTask task = task(ImportType.QUESTION_BANK, text);

        // 两块的桩互相等待对方到场：若实现退化为串行，首块等待超时失败，结果只剩一块
        CountDownLatch bothArrived = new CountDownLatch(2);
        AtomicInteger calls = new AtomicInteger();
        when(aiExtractionService.extractQuestions(anyString(), eq(SUBJECT))).thenAnswer(inv -> {
            int n = calls.incrementAndGet();
            bothArrived.countDown();
            assertTrue(bothArrived.await(5, TimeUnit.SECONDS), "分块未并行执行");
            return bankResult("第" + n + "章", "题目" + n);
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            DocumentImportService parallelService = new DocumentImportService(taskRepository, chunkRepository,
                    parserService, aiExtractionService, objectMapper, pool,
                    storedFileService, fileStorage, auditService);
            parallelService.aiExtract(TASK_ID, SUBJECT);
        } finally {
            pool.shutdownNow();
        }

        assertEquals(TaskStatus.REVIEWING, task.getStatus());
        assertTrue(task.getAiResult().contains("题目1"));
        assertTrue(task.getAiResult().contains("题目2"));
    }

    // ---- 学习资源分块合并 ----

    @Test
    void longText_resource_chunked_blocksAppended() {
        String text = ("知识点内容。\n").repeat(3000);
        DocumentImportTask task = task(ImportType.LEARNING_RESOURCE, text);
        LearningResourceExtractionResult part1 = new LearningResourceExtractionResult(SUBJECT, "计网讲义",
                new java.util.ArrayList<>(List.of(new LearningResourceExtractionResult.Block(
                        "板块1", "摘要1", List.of("要点"), List.of(), "1-2"))));
        LearningResourceExtractionResult part2 = new LearningResourceExtractionResult(SUBJECT, null,
                new java.util.ArrayList<>(List.of(new LearningResourceExtractionResult.Block(
                        "板块2", "摘要2", List.of("要点"), List.of(), "3-4"))));
        when(aiExtractionService.extractLearningResource(anyString(), eq(SUBJECT)))
                .thenReturn(part1, part2);

        service.aiExtract(TASK_ID, SUBJECT);

        assertEquals(TaskStatus.REVIEWING, task.getStatus());
        assertTrue(task.getAiResult().contains("板块1"));
        assertTrue(task.getAiResult().contains("计网讲义"));
    }

    // ---- 异步触发前置校验 ----

    @Test
    void prepareAiExtract_setsExtractingStatus() {
        DocumentImportTask task = task(ImportType.QUESTION_BANK, "有内容");
        task.setStatus(TaskStatus.UPLOADED);

        service.prepareAiExtract(TASK_ID);

        assertEquals(TaskStatus.AI_EXTRACTING, task.getStatus());
        verify(taskRepository).save(task);
    }

    @Test
    void prepareAiExtract_withoutParsedText_throws() {
        task(ImportType.QUESTION_BANK, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.prepareAiExtract(TASK_ID));

        assertEquals(ErrorCode.DATA_NOT_READY, ex.getErrorCode());
    }
}
