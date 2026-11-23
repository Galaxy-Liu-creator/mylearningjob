package com.example.learning.document.upload;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.document.service.DocumentImportService;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectApplicationRepository;
import com.example.learning.subject.repository.SubjectRepository;
import com.example.learning.subject.service.SubjectCatalogService;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ImportUploadRetryAndDeleteTest {

    private ImportUploadRepository repository;
    private SubjectRepository subjects;
    private CategoryRepository categories;
    private StoredFileService files;
    private DocumentImportService imports;
    private SubjectCatalogService catalog;
    private SubjectApplicationRepository applications;
    private UserRepository users;
    private DocumentImportTaskRepository tasks;
    private ImportUploadService service;

    @BeforeEach
    void setUp() {
        repository = mock(ImportUploadRepository.class);
        subjects = mock(SubjectRepository.class);
        categories = mock(CategoryRepository.class);
        files = mock(StoredFileService.class);
        imports = mock(DocumentImportService.class);
        catalog = mock(SubjectCatalogService.class);
        applications = mock(SubjectApplicationRepository.class);
        users = mock(UserRepository.class);
        tasks = mock(DocumentImportTaskRepository.class);
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        service = new ImportUploadService(repository, subjects, categories, files, imports, tx, catalog, applications, users, tasks);
        ReflectionTestUtils.setField(service, "maxBytes", 20_971_520L);
        when(subjects.findAllById(any())).thenReturn(List.of(subject(5L, "操作系统")));
        when(applications.findAllById(any())).thenReturn(List.of());
    }

    @Test
    void retryFailedUploadResetsRecordToUploadingInPlace() {
        ImportUpload failed = upload(3L, 1L, ImportUpload.Status.FAILED, null);
        ImportUpload reset = upload(3L, 1L, ImportUpload.Status.UPLOADING, null);
        reset.setFileName("操作系统-1 操作系统概述.pptx");
        reset.setSizeBytes(2_254_438L);
        when(repository.findByIdAndOwnerUserId(3L, 1L)).thenReturn(Optional.of(failed), Optional.of(reset));
        when(repository.resetForUploadRetry(eq(3L), eq(1L), eq(List.of(ImportUpload.Status.FAILED)),
                eq("操作系统-1 操作系统概述.pptx"), eq(2_254_438L), eq(ImportUpload.Status.UPLOADING), any(), any()))
                .thenReturn(1);

        ImportUploadVO vo = service.retry(3L, 1L, new RetryImportUploadRequest("操作系统-1 操作系统概述.pptx", 2_254_438L));

        assertEquals(3L, vo.id());
        assertEquals("UPLOADING", vo.status());
        assertEquals("UPLOADING", vo.phase());
        assertNull(vo.errorMessage());
        verify(catalog).enabled(5L);
    }

    @Test
    void retryParseFailedUploadRequeuesExistingTaskWithoutReupload() {
        ImportUpload failed = upload(4L, 1L, ImportUpload.Status.FAILED, 12L);
        ImportUpload queued = upload(4L, 1L, ImportUpload.Status.QUEUED, 12L);
        DocumentImportTask task = new DocumentImportTask();
        task.setId(12L);
        task.setStoredFileId(99L);
        task.setStatus(TaskStatus.FAILED);
        task.setErrorMessage("解析失败");

        when(repository.findByIdAndOwnerUserId(4L, 1L)).thenReturn(Optional.of(failed), Optional.of(queued));
        when(tasks.findByIdForUpdate(12L)).thenReturn(Optional.of(task));
        when(repository.resetForQueueRetry(eq(4L), eq(1L), eq(List.of(ImportUpload.Status.FAILED)),
                eq(ImportUpload.Status.QUEUED), any())).thenReturn(1);

        ImportUploadVO vo = service.retry(4L, 1L, null);

        assertEquals(TaskStatus.UPLOADED, task.getStatus());
        assertNull(task.getErrorMessage());
        assertEquals("QUEUED", vo.phase());
        verify(tasks).saveAndFlush(task);
    }

    @Test
    void retryRejectsNonFailedRecord() {
        ImportUpload done = upload(5L, 1L, ImportUpload.Status.DONE, 15L);
        when(repository.findByIdAndOwnerUserId(5L, 1L)).thenReturn(Optional.of(done));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.retry(5L, 1L, null));
        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
    }

    @Test
    void deleteAllowsFailedAndPublishedRecordsAndRejectsRunningRecords() {
        ImportUpload failed = upload(6L, 1L, ImportUpload.Status.FAILED, null);
        when(repository.findByIdAndOwnerUserId(6L, 1L)).thenReturn(Optional.of(failed));
        when(repository.deleteOwnedIfNotBusy(eq(6L), eq(1L), any())).thenReturn(1);
        assertDoesNotThrow(() -> service.delete(6L, 1L));
        verify(repository).deleteOwnedIfNotBusy(eq(6L), eq(1L), eq(List.of(ImportUpload.Status.VERIFYING, ImportUpload.Status.RUNNING)));

        ImportUpload running = upload(7L, 1L, ImportUpload.Status.RUNNING, 20L);
        when(repository.findByIdAndOwnerUserId(7L, 1L)).thenReturn(Optional.of(running));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.delete(7L, 1L));
        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
    }

    private static ImportUpload upload(Long id, Long owner, ImportUpload.Status status, Long taskId) {
        ImportUpload item = new ImportUpload();
        item.setId(id);
        item.setOwnerUserId(owner);
        item.setRequestId("req-" + id);
        item.setFileName("sample.pptx");
        item.setSizeBytes(1024L);
        item.setImportType(ImportType.QUESTION_BANK);
        item.setSubjectId(5L);
        item.setTaskId(taskId);
        item.setStatus(status);
        return item;
    }

    private static Subject subject(Long id, String name) {
        Subject s = new Subject();
        s.setId(id);
        s.setName(name);
        s.setStatus(1);
        return s;
    }
}
