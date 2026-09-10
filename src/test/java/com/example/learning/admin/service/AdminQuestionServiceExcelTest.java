package com.example.learning.admin.service;

import cn.idev.excel.FastExcel;
import com.example.learning.admin.dto.ImportResultVO;
import com.example.learning.admin.dto.QuestionExcelRow;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * AdminQuestionService Excel 导入导出单元测试。
 * Excel 数据用 FastExcel 在内存中生成（ByteArrayOutputStream → MockMultipartFile），
 * 不依赖磁盘上的真实文件；套题归属逻辑见 {@link AdminQuestionServiceSetTest}，此处只测入口串联。
 */
@ExtendWith(MockitoExtension.class)
class AdminQuestionServiceExcelTest {

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private QuestionOptionRepository optionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private DocumentImportTaskRepository taskRepository;

    @Mock
    private SubjectRepository subjectRepository;

    private AdminQuestionService service;

    @BeforeEach
    void setUp() {
        service = new AdminQuestionService(questionRepository, optionRepository,
                categoryRepository, taskRepository, subjectRepository);
    }

    // ===== 测试数据构造 =====

    private MockMultipartFile excelFile(List<QuestionExcelRow> rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FastExcel.write(out, QuestionExcelRow.class).sheet("题目").doWrite(rows);
        return new MockMultipartFile("file", "题库.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                out.toByteArray());
    }

    private QuestionExcelRow singleChoiceRow(String category, String content, String answer) {
        QuestionExcelRow row = new QuestionExcelRow();
        row.setCategory(category);
        row.setType("单选");
        row.setContent(content);
        row.setOptionA("选项甲");
        row.setOptionB("选项乙");
        row.setAnswer(answer);
        row.setDifficulty(2);
        return row;
    }

    private QuestionExcelRow judgeRow(String category, String content) {
        QuestionExcelRow row = new QuestionExcelRow();
        row.setCategory(category);
        row.setType("判断");
        row.setContent(content);
        row.setAnswer("T");
        row.setDifficulty(3);
        return row;
    }

    private Category category(Long id, String name, Long parentId) {
        Category category = new Category();
        category.setId(id);
        category.setName(name);
        category.setParentId(parentId);
        return category;
    }

    private void stubExistingCategory(String name, Long id) {
        when(categoryRepository.findFirstByName(name)).thenReturn(Optional.of(category(id, name, 1L)));
        when(categoryRepository.findById(id)).thenReturn(Optional.of(category(id, name, 1L)));
    }

    // ===== 导入：成功路径 =====

    @Test
    void importExcel_validSingleChoiceRow_savesQuestionAndOptions() {
        stubExistingCategory("第一章", 10L);

        ImportResultVO result = service.importExcel(
                excelFile(List.of(singleChoiceRow("第一章", "1+1等于几？", "B"))), null);

        assertEquals(1, result.successCount());
        assertEquals(0, result.failCount());
        assertTrue(result.errors().isEmpty());

        ArgumentCaptor<Question> questionCaptor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(questionCaptor.capture());
        Question saved = questionCaptor.getValue();
        assertEquals(10L, saved.getCategoryId());
        assertEquals(QuestionType.SINGLE, saved.getType());
        assertEquals("1+1等于几？", saved.getContent());
        assertEquals("B", saved.getAnswer());
        assertEquals(2, saved.getDifficulty());
        assertEquals(1, saved.getStatus());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QuestionOption>> optionCaptor = ArgumentCaptor.forClass(List.class);
        verify(optionRepository).saveAll(optionCaptor.capture());
        assertEquals(List.of("A", "B"),
                optionCaptor.getValue().stream().map(QuestionOption::getLabel).toList());
    }

    @Test
    void importExcel_multipleChoiceAnswer_isNormalizedToSortedUppercase() {
        stubExistingCategory("第一章", 10L);
        QuestionExcelRow row = singleChoiceRow("第一章", "多选题干", "C,A");
        row.setType("多选");
        row.setOptionC("选项丙");

        ImportResultVO result = service.importExcel(excelFile(List.of(row)), null);

        assertEquals(1, result.successCount());
        ArgumentCaptor<Question> captor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(captor.capture());
        assertEquals("A,C", captor.getValue().getAnswer());
    }

    @Test
    void importExcel_unknownCategory_autoCreatedUnderDefaultSubject() {
        when(categoryRepository.findFirstByName("新章节")).thenReturn(Optional.empty());
        when(categoryRepository.findFirstByNameAndParentIdIsNull("默认科目")).thenReturn(Optional.empty());
        AtomicLong idGen = new AtomicLong(100);
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> {
            Category c = inv.getArgument(0);
            c.setId(idGen.getAndIncrement());
            return c;
        });
        when(categoryRepository.findById(101L)).thenReturn(Optional.of(category(101L, "新章节", 100L)));

        ImportResultVO result = service.importExcel(
                excelFile(List.of(judgeRow("新章节", "判断题干"))), null);

        assertEquals(1, result.successCount());
        ArgumentCaptor<Category> categoryCaptor = ArgumentCaptor.forClass(Category.class);
        verify(categoryRepository, times(2)).save(categoryCaptor.capture());
        Category subject = categoryCaptor.getAllValues().get(0);
        Category chapter = categoryCaptor.getAllValues().get(1);
        assertEquals("默认科目", subject.getName());
        assertNull(subject.getParentId());
        assertEquals("新章节", chapter.getName());
        assertEquals(100L, chapter.getParentId());

        ArgumentCaptor<Question> questionCaptor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(questionCaptor.capture());
        assertEquals(101L, questionCaptor.getValue().getCategoryId());
    }

    // ===== 导入：行级校验失败 =====

    @Test
    void importExcel_invalidQuestionType_reportsRowError() {
        QuestionExcelRow row = judgeRow("第一章", "题干");
        row.setType("填空");

        ImportResultVO result = service.importExcel(excelFile(List.of(row)), null);

        assertEquals(0, result.successCount());
        assertEquals(1, result.failCount());
        assertEquals(2, result.errors().get(0).row()); // 首行数据在 Excel 第 2 行
        assertTrue(result.errors().get(0).message().contains("题型无效"));
        verifyNoInteractions(questionRepository);
    }

    @Test
    void importExcel_blankContent_reportsRowError() {
        QuestionExcelRow row = judgeRow("第一章", null);

        ImportResultVO result = service.importExcel(excelFile(List.of(row)), null);

        assertEquals(1, result.failCount());
        assertTrue(result.errors().get(0).message().contains("题干不能为空"));
        verifyNoInteractions(questionRepository);
    }

    @Test
    void importExcel_difficultyOutOfRange_reportsRowError() {
        QuestionExcelRow row = judgeRow("第一章", "题干");
        row.setDifficulty(9);

        ImportResultVO result = service.importExcel(excelFile(List.of(row)), null);

        assertEquals(1, result.failCount());
        assertTrue(result.errors().get(0).message().contains("难度须为1-5"));
        verifyNoInteractions(questionRepository);
    }

    @Test
    void importExcel_answerNotInOptions_reportsRowError() {
        stubExistingCategory("第一章", 10L);

        ImportResultVO result = service.importExcel(
                excelFile(List.of(singleChoiceRow("第一章", "题干", "C"))), null);

        assertEquals(1, result.failCount());
        assertTrue(result.errors().get(0).message().contains("答案与选项不匹配"));
        verify(questionRepository, never()).save(any());
    }

    @Test
    void importExcel_mixedRows_countsSuccessAndFailureSeparately() {
        stubExistingCategory("第一章", 10L);
        QuestionExcelRow bad = judgeRow("第一章", "题干");
        bad.setType("简答");

        ImportResultVO result = service.importExcel(
                excelFile(List.of(judgeRow("第一章", "好题"), bad)), null);

        assertEquals(1, result.successCount());
        assertEquals(1, result.failCount());
        assertEquals(3, result.errors().get(0).row()); // 第二条数据行 = Excel 第 3 行
    }

    // ===== 导入：套题归属 =====

    @Test
    void importExcel_setNotPublished_throwsParamError() {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(7L);
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.REVIEWING);
        when(taskRepository.findById(7L)).thenReturn(Optional.of(task));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importExcel(excelFile(List.of()), 7L));

        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        verifyNoInteractions(questionRepository);
    }

    @Test
    void importExcel_archivedSet_returnsStableConflict() {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(7L);
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.ARCHIVED);
        when(taskRepository.findById(7L)).thenReturn(Optional.of(task));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importExcel(excelFile(List.of()), 7L));

        assertEquals(ErrorCode.IMPORT_TASK_ARCHIVED, ex.getErrorCode());
        verifyNoInteractions(questionRepository);
    }

    @Test
    void importExcel_withPublishedSet_assignsStoredFileSource() {
        stubExistingCategory("第一章", 10L);
        DocumentImportTask task = new DocumentImportTask();
        task.setId(7L);
        task.setStoredFileId(88L);
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.PUBLISHED);
        task.setSubjectId(null); // 无学科时不做分类对齐
        when(taskRepository.findById(7L)).thenReturn(Optional.of(task));

        ImportResultVO result = service.importExcel(
                excelFile(List.of(judgeRow("第一章", "题干"))), 7L);

        assertEquals(1, result.successCount());
        ArgumentCaptor<Question> captor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(captor.capture());
        assertEquals("stored-file:88", captor.getValue().getSourceFileUrl());
        assertEquals(88L, captor.getValue().getSourceStoredFileId());
        assertEquals(10L, captor.getValue().getCategoryId());
    }

    // ===== 导出 =====

    @Test
    void exportExcel_writesXlsxAttachmentWithQuestionRows() {
        Question question = new Question();
        question.setId(1L);
        question.setCategoryId(10L);
        question.setType(QuestionType.JUDGE);
        question.setContent("导出的判断题");
        question.setAnswer("T");
        question.setDifficulty(3);
        question.setStatus(1);
        when(questionRepository.findAll()).thenReturn(List.of(question));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(anyList())).thenReturn(List.of());
        when(categoryRepository.findAllById(Set.of(10L)))
                .thenReturn(List.of(category(10L, "第一章", 1L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportExcel(null, response);

        assertTrue(response.getContentType()
                .contains("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        assertTrue(response.getHeader("Content-Disposition").contains("attachment; filename*=UTF-8''"));

        // 写出的 Excel 能被 FastExcel 读回，且行内容正确
        List<QuestionExcelRow> rows = FastExcel
                .read(new ByteArrayInputStream(response.getContentAsByteArray()))
                .head(QuestionExcelRow.class)
                .sheet()
                .doReadSync();
        assertEquals(1, rows.size());
        assertEquals("第一章", rows.get(0).getCategory());
        assertEquals("判断", rows.get(0).getType());
        assertEquals("导出的判断题", rows.get(0).getContent());
        assertEquals("T", rows.get(0).getAnswer());
        assertEquals(3, rows.get(0).getDifficulty());
    }

    @Test
    void exportExcel_sanitizesFormulaPrefixesWithoutFormulaNodes() throws Exception {
        Question question = new Question();
        question.setId(1L);
        question.setCategoryId(10L);
        question.setType(QuestionType.JUDGE);
        question.setContent("\t=SUM(A1:A2)");
        question.setAnswer("T");
        question.setReferenceAnswer(" @cmd");
        question.setAnalysis("-42");
        question.setDifficulty(3);
        question.setStatus(1);
        when(questionRepository.findAll()).thenReturn(List.of(question));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(anyList())).thenReturn(List.of());
        when(categoryRepository.findAllById(Set.of(10L)))
                .thenReturn(List.of(category(10L, "+第一章", 1L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportExcel(null, response);

        List<QuestionExcelRow> rows = FastExcel
                .read(new ByteArrayInputStream(response.getContentAsByteArray()))
                .head(QuestionExcelRow.class)
                .sheet()
                .doReadSync();
        assertEquals("'\t=SUM(A1:A2)", rows.get(0).getContent());
        assertEquals("'+第一章", rows.get(0).getCategory());
        assertEquals("' @cmd", rows.get(0).getReferenceAnswer());
        assertEquals("'-42", rows.get(0).getAnalysis());

        Path workbook = Files.createTempFile("question-export-", ".xlsx");
        try {
            Files.write(workbook, response.getContentAsByteArray());
            try (ZipFile zip = new ZipFile(workbook.toFile())) {
                java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    java.util.zip.ZipEntry entry = entries.nextElement();
                    if (entry.getName().startsWith("xl/worksheets/") && entry.getName().endsWith(".xml")) {
                        try (var input = zip.getInputStream(entry)) {
                            String xml = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                            assertFalse(xml.contains("<f"), "XLSX 不应包含公式节点");
                        }
                    }
                }
            }
        } finally {
            Files.deleteIfExists(workbook);
        }
    }
}
