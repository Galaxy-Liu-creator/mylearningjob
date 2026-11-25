package com.example.learning.document.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentChunk;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportAssetRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.FileCleanupControlAuditRepository;
import com.example.learning.file.repository.FileCleanupControlRepository;
import com.example.learning.file.repository.FileCleanupItemAuditRepository;
import com.example.learning.file.repository.FileCleanupRunRepository;
import com.example.learning.file.repository.StoredFilePublicationAuditRepository;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.file.service.FileAccessAuthorizer;
import com.example.learning.file.service.FileSignatureVerifier;
import com.example.learning.file.service.FileStorage;
import com.example.learning.file.service.MalwareScanner;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceAssetRepository;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.resource.service.LearningResourceService;
import com.example.learning.security.AuthUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MarkdownImportPipelineTest {

    @TempDir
    Path tempDir;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void storedFileServiceAcceptsMarkdownAndRejectsDisguisedPayloads() {
        StoredFileRepository repo = mock(StoredFileRepository.class);
        FileStorage storage = mock(FileStorage.class);
        MalwareScanner scanner = mock(MalwareScanner.class);
        when(repo.sumUploadedSince(eq(7L), any())).thenReturn(0L);
        when(repo.save(any(StoredFile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(storage.path(any())).thenReturn(tempDir.resolve("dummy"));
        when(scanner.scan(any())).thenReturn(MalwareScanner.Result.CLEAN);

        StoredFileService service = new StoredFileService(
                repo, storage, new FileSignatureVerifier(), scanner,
                mock(FileAccessAuthorizer.class),
                mock(StoredFilePublicationAuditRepository.class),
                mock(FileCleanupControlRepository.class),
                mock(FileCleanupControlAuditRepository.class),
                mock(FileCleanupRunRepository.class),
                mock(FileCleanupItemAuditRepository.class),
                new SimpleMeterRegistry()
        );
        ReflectionTestUtils.setField(service, "maxDailyBytes", 200L * 1024 * 1024);
        ReflectionTestUtils.setField(service, "maxImportBytes", 20L * 1024 * 1024);
        ReflectionTestUtils.setField(service, "malwareScanRequired", false);

        MockMultipartFile validMd = new MockMultipartFile(
                "file", "第三章 进程同步.md", "text/markdown",
                "# 第三章 进程同步\n\n## 信号量\nPV 操作原文内容。\n".getBytes(StandardCharsets.UTF_8));
        StoredFile stored = service.uploadImportDocument(7L, validMd);
        assertEquals("text/markdown", stored.getDetectedMediaType());
        assertEquals(StoredFile.Status.SAFE, stored.getStatus());

        MockMultipartFile htmlDisguisedAsMd = new MockMultipartFile(
                "file", "evil.md", "text/markdown",
                "<!DOCTYPE html><html><body><script>alert(1)</script></body></html>".getBytes(StandardCharsets.UTF_8));
        assertThrows(BusinessException.class, () -> service.uploadImportDocument(7L, htmlDisguisedAsMd));

        MockMultipartFile pdfDisguisedAsMd = new MockMultipartFile(
                "file", "fake.md", "text/markdown",
                "%PDF-1.7\n1 0 obj\n".getBytes(StandardCharsets.US_ASCII));
        assertThrows(BusinessException.class, () -> service.uploadImportDocument(7L, pdfDisguisedAsMd));

        MockMultipartFile binaryDisguisedAsMd = new MockMultipartFile(
                "file", "bin.md", "text/markdown",
                new byte[]{'#', ' ', 0x00, 0x01, 'A'});
        assertThrows(BusinessException.class, () -> service.uploadImportDocument(7L, binaryDisguisedAsMd));

        MockMultipartFile plainTxt = new MockMultipartFile(
                "file", "notes.txt", "text/plain",
                "plain text not allowed for import".getBytes(StandardCharsets.UTF_8));
        assertThrows(BusinessException.class, () -> service.uploadImportDocument(7L, plainTxt));

        // 常见真实场景：带 UTF-8 BOM、含 HTML 代码块、无 # 开头的纯中文笔记、.markdown 扩展名均应正常接收
        MockMultipartFile bomAndCodeMd = new MockMultipartFile(
                "file", "web-notes.markdown", "application/octet-stream",
                ("\uFEFF---\ntitle: HTML 基础\n---\n\n正文说明。\n\n```html\n<div class=\"box\">hello</div>\n```\n")
                        .getBytes(StandardCharsets.UTF_8));
        StoredFile bomStored = service.uploadImportDocument(7L, bomAndCodeMd);
        assertEquals("text/markdown", bomStored.getDetectedMediaType());
        assertEquals(StoredFile.Status.SAFE, bomStored.getStatus());

        MockMultipartFile plainChineseMd = new MockMultipartFile(
                "file", "速记.md", "text/plain",
                "操作系统负责管理 CPU 与内存。\n- 并发\n- 共享\n".getBytes(StandardCharsets.UTF_8));
        StoredFile plainChineseStored = service.uploadImportDocument(7L, plainChineseMd);
        assertEquals("text/markdown", plainChineseStored.getDetectedMediaType());
    }

    @Test
    void parseDocumentSkipsAiExtractionForMarkdownLearningResourceAndPersistsRagChunks() throws Exception {
        Path mdPath = tempDir.resolve("os-notes.md");
        String rawMd = "# 第一章 概述\n\n## 1.1 定义\n操作系统管理硬件与软件资源。\n\n## 1.2 特征\n并发、共享、虚拟、异步。\n";
        Files.writeString(mdPath, rawMd, StandardCharsets.UTF_8);

        DocumentImportTaskRepository taskRepo = mock(DocumentImportTaskRepository.class);
        DocumentChunkRepository chunkRepo = mock(DocumentChunkRepository.class);
        AiExtractionService aiService = mock(AiExtractionService.class);
        StoredFileService storedFileService = mock(StoredFileService.class);
        FileStorage fileStorage = mock(FileStorage.class);
        ImportTaskAuditService auditService = mock(ImportTaskAuditService.class);
        DocumentImportAssetRepository assetRepo = mock(DocumentImportAssetRepository.class);

        DocumentImportTask task = new DocumentImportTask();
        task.setId(42L);
        task.setOwnerUserId(7L);
        task.setStoredFileId(99L);
        task.setFileName("os-notes.md");
        task.setFileType("text/markdown");
        task.setImportType(ImportType.LEARNING_RESOURCE);
        task.setStatus(TaskStatus.UPLOADED);

        StoredFile stored = new StoredFile();
        stored.setId(99L);
        stored.setStorageKey("import/os-notes.md");
        stored.setDetectedMediaType("text/markdown");

        when(taskRepo.findById(42L)).thenReturn(Optional.of(task));
        when(taskRepo.save(any(DocumentImportTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(storedFileService.requireSafe(99L, 7L, StoredFile.Purpose.IMPORT_DOCUMENT, false)).thenReturn(stored);
        when(fileStorage.path("import/os-notes.md")).thenReturn(mdPath);

        DocumentImportService importService = new DocumentImportService(
                taskRepo, chunkRepo, new DocumentParserService(), aiService,
                objectMapper, Runnable::run, storedFileService, fileStorage, auditService, assetRepo);

        importService.parseDocument(42L, 7L, false);

        verifyNoInteractions(aiService);
        verify(chunkRepo, atLeastOnce()).save(any(DocumentChunk.class));
        assertEquals(TaskStatus.REVIEWING, task.getStatus());
        assertEquals(rawMd, task.getExtractedText());
        assertNotNull(task.getAiResult());

        LearningResourceExtractionResult parsed = objectMapper.readValue(
                task.getAiResult(), LearningResourceExtractionResult.class);
        assertEquals("第一章 概述", parsed.getTitle());
        assertEquals(2, parsed.getBlocks().size());
        assertEquals("1.1 定义", parsed.getBlocks().get(0).getTitle());
        assertEquals("1.2 特征", parsed.getBlocks().get(1).getTitle());

        // 即使被手动调用 aiExtract，也绝不会触发大模型调用
        importService.aiExtract(42L, "操作系统");
        verifyNoInteractions(aiService);
    }

    @Test
    void createTaskRejectsMarkdownForQuestionBankAndResourceDetailSetsRawMarkdownFlag() {
        DocumentImportTaskRepository taskRepo = mock(DocumentImportTaskRepository.class);
        StoredFileService storedFileService = mock(StoredFileService.class);
        StoredFile mdStored = new StoredFile();
        mdStored.setId(101L);
        mdStored.setOriginalName("quiz.md");
        mdStored.setDetectedMediaType("text/markdown");
        when(storedFileService.requireSafeAndRetainForReference(101L, 7L, StoredFile.Purpose.IMPORT_DOCUMENT, false))
                .thenReturn(mdStored);

        DocumentImportService importService = new DocumentImportService(
                taskRepo, mock(DocumentChunkRepository.class), new DocumentParserService(),
                mock(AiExtractionService.class), objectMapper, Runnable::run,
                storedFileService, mock(FileStorage.class), mock(ImportTaskAuditService.class), null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> importService.createTask("quiz.md", 101L, ImportType.QUESTION_BANK, 1L, null, 7L));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());

        // 验证 LearningResourceService.getResourceDetail 正确暴露 rawMarkdown 标识
        LearningResourceRepository resourceRepo = mock(LearningResourceRepository.class);
        LearningResourceBlockRepository blockRepo = mock(LearningResourceBlockRepository.class);
        LearningResource resource = new LearningResource();
        resource.setId(55L);
        resource.setSubjectId(5L);
        resource.setTaskId(42L);
        resource.setTitle("第四章 内存管理");
        resource.setStatus(ResourceStatus.PUBLISHED);

        DocumentImportTask mdTask = new DocumentImportTask();
        mdTask.setId(42L);
        mdTask.setFileName("ch4.md");
        mdTask.setFileType("text/markdown");

        when(resourceRepo.findById(55L)).thenReturn(Optional.of(resource));
        when(blockRepo.findByResourceIdOrderBySort(55L)).thenReturn(List.of());
        when(taskRepo.findById(42L)).thenReturn(Optional.of(mdTask));

        LearningResourceService resourceService = new LearningResourceService(
                resourceRepo, blockRepo, taskRepo, objectMapper, storedFileService,
                mock(DocumentImportAssetRepository.class), mock(LearningResourceAssetRepository.class));

        AuthUser reader = new AuthUser(9L, "student", "ROLE_USER", null, null);
        ResourceVO vo = resourceService.getResourceDetail(55L, reader);
        assertTrue(vo.rawMarkdown());
    }
}
