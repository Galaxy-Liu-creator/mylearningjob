package com.example.learning.document.service;

import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.FileStorage;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.AuthUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * DocumentImportService 任务状态机单元测试：
 * UPLOADED → PARSING → AI_EXTRACTING / FAILED → PUBLISHED。
 * 分块抽取逻辑见 {@link DocumentImportServiceChunkTest}，此处不重复。
 */
@ExtendWith(MockitoExtension.class)
class DocumentImportServiceStateTest {

    private static final Long TASK_ID = 1L;
    private static final Long OWNER_ID = 10L;
    private static final Long FILE_ID = 101L;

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

    @BeforeEach
    void setUp() {
        // 同步执行器：分块并行逻辑退化为顺序执行，保证 Mockito 桩按序命中
        service = new DocumentImportService(taskRepository, chunkRepository,
                parserService, aiExtractionService, new ObjectMapper(), Runnable::run,
                storedFileService, fileStorage, auditService);
    }

    private DocumentImportTask uploadedTask() {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(TASK_ID);
        task.setFileName("讲义.pdf");
        task.setStoredFileId(FILE_ID);
        task.setOwnerUserId(OWNER_ID);
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.UPLOADED);
        return task;
    }

    // ===== createTask =====

    @Test
    void createTask_initialStatusIsUploaded() {
        StoredFile stored = storedFile();
        when(storedFileService.requireSafeAndRetainForReference(FILE_ID, OWNER_ID,
                StoredFile.Purpose.IMPORT_DOCUMENT, false)).thenReturn(stored);
        when(taskRepository.saveAndFlush(any(DocumentImportTask.class))).thenAnswer(inv -> inv.getArgument(0));

        DocumentImportTask created = service.createTask("讲义.pdf", FILE_ID,
                ImportType.QUESTION_BANK, 5L, 10L, OWNER_ID);

        assertEquals(TaskStatus.UPLOADED, created.getStatus());
        assertEquals("讲义.pdf", created.getFileName());
        assertEquals(FILE_ID, created.getStoredFileId());
        assertEquals(ImportType.QUESTION_BANK, created.getImportType());
        assertEquals(5L, created.getSubjectId());
        assertEquals(10L, created.getCategoryId());
        verify(storedFileService).requireSafeAndRetainForReference(FILE_ID, OWNER_ID,
                StoredFile.Purpose.IMPORT_DOCUMENT, false);
    }

    @Test
    void createTask_existingStoredFileIsRejectedBeforeInsert() {
        StoredFile stored = storedFile();
        when(storedFileService.requireSafeAndRetainForReference(FILE_ID, OWNER_ID,
                StoredFile.Purpose.IMPORT_DOCUMENT, false)).thenReturn(stored);
        when(taskRepository.existsByStoredFileId(FILE_ID)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createTask("讲义.pdf", FILE_ID,
                        ImportType.QUESTION_BANK, 5L, 10L, OWNER_ID));

        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
        verify(taskRepository, never()).saveAndFlush(any());
    }

    @Test
    void createTask_concurrentDuplicateIsMappedToStableConflict() {
        StoredFile stored = storedFile();
        when(storedFileService.requireSafeAndRetainForReference(FILE_ID, OWNER_ID,
                StoredFile.Purpose.IMPORT_DOCUMENT, false)).thenReturn(stored);
        when(taskRepository.saveAndFlush(any(DocumentImportTask.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate stored_file_id"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createTask("讲义.pdf", FILE_ID,
                        ImportType.QUESTION_BANK, 5L, 10L, OWNER_ID));

        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
    }

    // ===== parseDocument =====

    @Test
    void parseDocument_success_advancesToAiExtractingAndStoresText() {
        DocumentImportTask task = uploadedTask();
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));
        // 真实 JpaRepository.save 永远返回持久化后的实例（游离态时是 merge 出的新对象），
        // 不 stub 会返回 null，与生产行为不符。
        when(taskRepository.save(any(DocumentImportTask.class))).thenAnswer(inv -> inv.getArgument(0));
        String expectedPath = mockStoredFilePath();
        when(parserService.parseDocument(expectedPath)).thenReturn("解析出的正文");

        service.parseDocument(TASK_ID, OWNER_ID, false);

        assertEquals(TaskStatus.AI_EXTRACTING, task.getStatus());
        assertEquals("解析出的正文", task.getExtractedText());
        assertNull(task.getErrorMessage());
        // 状态两次落库：PARSING 一次 + AI_EXTRACTING 一次
        verify(taskRepository, times(2)).save(task);
    }

    @Test
    void parseDocument_parserFails_marksFailedWithErrorMessageAndThrows() {
        DocumentImportTask task = uploadedTask();
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));
        // 真实 JpaRepository.save 永远返回持久化后的实例（游离态时是 merge 出的新对象），
        // 不 stub 会返回 null，与生产行为不符。
        when(taskRepository.save(any(DocumentImportTask.class))).thenAnswer(inv -> inv.getArgument(0));
        mockStoredFilePath();
        when(parserService.parseDocument(anyString())).thenThrow(new RuntimeException("文件损坏"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.parseDocument(TASK_ID, OWNER_ID, false));

        assertEquals(ErrorCode.PARSE_FAILED, ex.getErrorCode());
        assertEquals(TaskStatus.FAILED, task.getStatus());
        assertEquals("文件损坏", task.getErrorMessage());
        // FAILED 状态必须落库（PARSING 一次 + FAILED 一次）
        ArgumentCaptor<DocumentImportTask> captor = ArgumentCaptor.forClass(DocumentImportTask.class);
        verify(taskRepository, times(2)).save(captor.capture());
        assertEquals(TaskStatus.FAILED, captor.getValue().getStatus());
    }

    @Test
    void parseDocument_taskMissing_throwsTaskNotFound() {
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.parseDocument(TASK_ID, OWNER_ID, false));

        assertEquals(ErrorCode.TASK_NOT_FOUND, ex.getErrorCode());
        verifyNoInteractions(parserService);
    }

    @Test
    void parseDocument_legacyTask_isFrozenBeforeStorageAccess() {
        DocumentImportTask task = uploadedTask();
        task.setStoredFileId(null);
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.parseDocument(TASK_ID, OWNER_ID, false));

        assertEquals(ErrorCode.INVALID_OPERATION, ex.getErrorCode());
        verifyNoInteractions(parserService);
        verifyNoInteractions(fileStorage);
    }

    @Test
    void getTaskForActor_nonOwner_isForbidden() {
        DocumentImportTask task = uploadedTask();
        task.setOwnerUserId(10L);
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getTaskForActor(TASK_ID, 11L, false));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void getTaskForActor_admin_canReadLegacyOwnerlessTask() {
        DocumentImportTask task = uploadedTask();
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));

        assertSame(task, service.getTaskForActor(TASK_ID, 99L, true));
    }

    @Test
    void updatePreview_ownerWithMatchingVersion_persistsJson() {
        DocumentImportTask task = uploadedTask();
        task.setOwnerUserId(10L);
        task.setVersion(2L);
        task.setStatus(TaskStatus.REVIEWING);
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));
        when(taskRepository.saveAndFlush(task)).thenReturn(task);

        DocumentImportTask updated = service.updatePreview(
                TASK_ID, 10L, false, 2L, "{\"chapters\":[]}");

        assertEquals("{\"chapters\":[]}", updated.getAiResult());
        verify(taskRepository).saveAndFlush(task);
    }

    @Test
    void updatePreview_staleVersion_isRejected() {
        DocumentImportTask task = uploadedTask();
        task.setOwnerUserId(10L);
        task.setVersion(3L);
        task.setStatus(TaskStatus.REVIEWING);
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updatePreview(TASK_ID, 10L, false, 2L, "{}"));

        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
        verify(taskRepository, never()).saveAndFlush(any());
    }

    // ===== markAsPublished =====

    @Test
    void markAsPublished_setsPublishedStatus() {
        DocumentImportTask task = uploadedTask();
        task.setStatus(TaskStatus.REVIEWING);
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));

        service.markAsPublished(TASK_ID, OWNER_ID);

        assertEquals(TaskStatus.PUBLISHED, task.getStatus());
        verify(taskRepository).save(task);
    }

    @Test
    void markAsPublished_taskMissing_throwsTaskNotFound() {
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.markAsPublished(TASK_ID, OWNER_ID));

        assertEquals(ErrorCode.TASK_NOT_FOUND, ex.getErrorCode());
    }

    // ===== getTask =====

    @Test
    void getTask_found_returnsTask() {
        DocumentImportTask task = uploadedTask();
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));

        assertSame(task, service.getTask(TASK_ID));
    }

    @Test
    void getTask_missing_throwsTaskNotFound() {
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getTask(TASK_ID));

        assertEquals(ErrorCode.TASK_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void capabilitiesDistinguishOwnerReviewerAndFrozenTasks() {
        DocumentImportTask task = uploadedTask();
        task.setSubjectId(3L);
        task.setStatus(TaskStatus.REVIEWING);
        AuthUser owner = new AuthUser(OWNER_ID, "owner", "ROLE_USER", "jti", null);
        AuthUser reviewer = new AuthUser(11L, "reviewer", "ROLE_REVIEWER", "jti", null);
        AuthUser other = new AuthUser(12L, "other", "ROLE_USER", "jti", null);

        assertEquals(new DocumentImportService.TaskCapabilities(true, false, false), service.capabilities(task, owner));
        assertEquals(new DocumentImportService.TaskCapabilities(true, true, false), service.capabilities(task, reviewer));
        assertEquals(new DocumentImportService.TaskCapabilities(false, false, false), service.capabilities(task, other));

        task.setSubjectId(null);
        task.setSubjectApplicationId(8L);
        assertEquals(new DocumentImportService.TaskCapabilities(true, false, false), service.capabilities(task, reviewer));

        task.setStoredFileId(null);
        assertEquals(new DocumentImportService.TaskCapabilities(false, false, true), service.capabilities(task, reviewer));
    }

    @Test
    void archivedTaskRejectsAllMutationsWithStableConflictCode() {
        DocumentImportTask task = uploadedTask();
        task.setStatus(TaskStatus.ARCHIVED);
        task.setExtractedText("parsed");
        task.setAiResult("{}");
        task.setVersion(2L);
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));

        assertArchived(() -> service.parseDocument(TASK_ID, OWNER_ID, false));
        assertArchived(() -> service.prepareAiExtract(TASK_ID, OWNER_ID, false));
        assertArchived(() -> service.updatePreview(TASK_ID, OWNER_ID, false, 2L, "{}"));
        assertArchived(() -> service.markAsPublished(TASK_ID, OWNER_ID));

        verify(taskRepository, never()).save(any());
        verify(taskRepository, never()).saveAndFlush(any());
        verifyNoInteractions(parserService, fileStorage);
    }

    @Test
    void taskListsExcludeArchivedStatusAtRepositoryBoundary() {
        service.getTasksBySubjectForActor(5L, OWNER_ID, true);
        verify(taskRepository).findBySubjectIdAndStatusNotOrderByCreatedAtDesc(5L, TaskStatus.ARCHIVED);

        service.getTasksBySubjectForActor(5L, OWNER_ID, false);
        verify(taskRepository).findBySubjectIdAndOwnerUserIdAndStatusNotOrderByCreatedAtDesc(
                5L, OWNER_ID, TaskStatus.ARCHIVED);
    }

    @Test
    void archivedTaskCapabilitiesAreReadOnly() {
        DocumentImportTask task = uploadedTask();
        task.setStatus(TaskStatus.ARCHIVED);
        AuthUser reviewer = new AuthUser(11L, "reviewer", "ROLE_REVIEWER", "jti", null);

        assertEquals(new DocumentImportService.TaskCapabilities(false, false, true),
                service.capabilities(task, reviewer));
    }

    private void assertArchived(org.junit.jupiter.api.function.Executable action) {
        BusinessException ex = assertThrows(BusinessException.class, action);
        assertEquals(ErrorCode.IMPORT_TASK_ARCHIVED, ex.getErrorCode());
    }

    private StoredFile storedFile() {
        StoredFile stored = new StoredFile();
        stored.setId(FILE_ID);
        stored.setOriginalName("讲义.pdf");
        stored.setStorageKey("import/secure-doc.pdf");
        stored.setDetectedMediaType("application/pdf");
        return stored;
    }

    private String mockStoredFilePath() {
        StoredFile stored = storedFile();
        when(storedFileService.requireSafe(FILE_ID, OWNER_ID,
                StoredFile.Purpose.IMPORT_DOCUMENT, false)).thenReturn(stored);
        Path path = Path.of("/secure/import/secure-doc.pdf");
        when(fileStorage.path(stored.getStorageKey())).thenReturn(path);
        return path.toString();
    }
}
