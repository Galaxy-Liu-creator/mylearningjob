package com.example.learning.document.service;
import com.example.learning.resource.service.LearningResourceService;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportAsset;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportAssetRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.document.service.DocumentImportService;
import com.example.learning.document.service.DocumentParserService;
import com.example.learning.document.service.ImportTaskAuditService;
import com.example.learning.document.service.ParsedDocument;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.FileStorage;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.resource.dto.ResourceBlockVO;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.LearningResourceAsset;
import com.example.learning.resource.entity.LearningResourceBlock;
import com.example.learning.resource.repository.LearningResourceAssetRepository;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.AuthUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RichLearningResourcePipelineTest {

    @Mock private DocumentImportTaskRepository taskRepository;
    @Mock private DocumentChunkRepository chunkRepository;
    @Mock private DocumentParserService parserService;
    @Mock private AiExtractionService aiExtractionService;
    @Mock private StoredFileService storedFileService;
    @Mock private FileStorage fileStorage;
    @Mock private ImportTaskAuditService auditService;
    @Mock private DocumentImportAssetRepository importAssetRepository;
    @Mock private LearningResourceRepository resourceRepository;
    @Mock private LearningResourceBlockRepository blockRepository;
    @Mock private LearningResourceAssetRepository resourceAssetRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private DocumentImportService importService;
    private LearningResourceService resourceService;

    @BeforeEach
    void setUp() {
        importService = new DocumentImportService(
                taskRepository, chunkRepository, parserService, aiExtractionService, objectMapper,
                Runnable::run, storedFileService, fileStorage, auditService, importAssetRepository);
        resourceService = new LearningResourceService(
                resourceRepository, blockRepository, taskRepository, objectMapper,
                storedFileService, importAssetRepository, resourceAssetRepository);
    }

    @Test
    void parseAndExtract_storesDerivedImagesAndResolvesOnlyValidAssetKeys() throws Exception {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(10L);
        task.setOwnerUserId(1L);
        task.setStoredFileId(50L);
        task.setImportType(ImportType.LEARNING_RESOURCE);
        task.setFileType("application/vnd.openxmlformats-officedocument.presentationml.presentation");
        task.setStatus(TaskStatus.UPLOADED);
        task.setVersion(0L);

        StoredFile docFile = new StoredFile();
        docFile.setId(50L);
        docFile.setStorageKey("import_document/doc.pptx");
        StoredFile imgFile = new StoredFile();
        imgFile.setId(501L);

        when(taskRepository.findById(10L)).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(storedFileService.requireSafe(50L, 1L, StoredFile.Purpose.IMPORT_DOCUMENT, false)).thenReturn(docFile);
        when(fileStorage.path("import_document/doc.pptx")).thenReturn(Path.of("/tmp/doc.pptx"));
        when(parserService.parseRichDocument("/tmp/doc.pptx", task.getFileType()))
                .thenReturn(new ParsedDocument(
                        "=== 第 2 页 ===\n进程状态转换\n[文档图片 IMG_1 | 第2页 | 600x400]",
                        List.of(new ParsedDocument.ExtractedImage(
                                "IMG_1", 2, "page-2-fig-1.png", "image/png", new byte[]{1, 2, 3}, 600, 400))));
        when(storedFileService.storeDerivedImage(eq(1L), any(), eq("page-2-fig-1.png"))).thenReturn(imgFile);

        importService.parseDocument(10L, 1L, false);

        verify(importAssetRepository).deleteByTaskId(10L);
        ArgumentCaptor<DocumentImportAsset> assetCaptor = ArgumentCaptor.forClass(DocumentImportAsset.class);
        verify(importAssetRepository).save(assetCaptor.capture());
        assertEquals("IMG_1", assetCaptor.getValue().getAssetKey());
        assertEquals(501L, assetCaptor.getValue().getStoredFileId());

        // AI 输出包含真实 IMG_1 与幻觉 IMG_999
        LearningResourceExtractionResult aiOut = new LearningResourceExtractionResult(
                "操作系统", "第一章 进程管理",
                List.of(new LearningResourceExtractionResult.Block(
                        "进程状态转换",
                        "介绍三态与五态模型",
                        "### 三态模型\n运行、就绪、阻塞三态相互转换。",
                        List.of("就绪态等待 CPU 调度"),
                        List.of("I/O 请求触发运行态转阻塞态"),
                        List.of(new LearningResourceExtractionResult.WorkedExample(
                                "例 1", "某单核系统中有 3 个进程，最多有几个处于运行态？", "单核同一时刻仅 1 个进程占用 CPU。", "1 个")),
                        List.of(
                                new LearningResourceExtractionResult.BlockImage("IMG_1", null, "进程五态转换图", null, null, null),
                                new LearningResourceExtractionResult.BlockImage("IMG_999", null, "幻觉图", null, null, null)),
                        "2")));
        when(aiExtractionService.extractLearningResource(anyString(), eq("操作系统"))).thenReturn(aiOut);
        when(importAssetRepository.findByTaskIdOrderByIdAsc(10L)).thenReturn(List.of(assetCaptor.getValue()));

        importService.aiExtract(10L, "操作系统");

        LearningResourceExtractionResult saved = objectMapper.readValue(
                task.getAiResult(), LearningResourceExtractionResult.class);
        assertEquals(1, saved.getBlocks().get(0).getImages().size());
        assertEquals(501L, saved.getBlocks().get(0).getImages().get(0).getStoredFileId());
        assertEquals("进程五态转换图", saved.getBlocks().get(0).getImages().get(0).getCaption());
        assertEquals(1, saved.getBlocks().get(0).getWorkedExamples().size());
    }

    @Test
    void publishAndRead_persistsRichFieldsAndRejectsForgedAssetFileId() throws Exception {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(20L);
        task.setSubjectId(5L);
        task.setOwnerUserId(1L);
        task.setStoredFileId(60L);
        task.setImportType(ImportType.LEARNING_RESOURCE);

        DocumentImportAsset validAsset = new DocumentImportAsset();
        validAsset.setTaskId(20L);
        validAsset.setAssetKey("IMG_1");
        validAsset.setStoredFileId(601L);
        validAsset.setPageNo(3);
        validAsset.setWidth(800);
        validAsset.setHeight(500);

        // 1. 伪造不属于当前任务的 storedFileId=999 必须被显式拒绝
        LearningResourceExtractionResult forged = new LearningResourceExtractionResult(
                "操作系统", "伪造测试",
                List.of(new LearningResourceExtractionResult.Block(
                        "板块", "摘要", "正文", List.of("要点"), List.of(), List.of(),
                        List.of(new LearningResourceExtractionResult.BlockImage("IMG_X", 999L, "越权图", 1, 100, 100)),
                        "1")));
        task.setAiResult(objectMapper.writeValueAsString(forged));
        when(importAssetRepository.findByTaskIdOrderByIdAsc(20L)).thenReturn(List.of(validAsset));
        when(resourceRepository.save(any())).thenAnswer(inv -> {
            LearningResource r = inv.getArgument(0);
            r.setId(88L);
            return r;
        });

        BusinessException ex = assertThrows(BusinessException.class, () -> resourceService.publishFromImportTask(task));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());

        // 2. 合法资产正常发布、加锁、写关联表并按受控 URL 回读
        LearningResourceExtractionResult valid = new LearningResourceExtractionResult(
                "操作系统", "第一章 概述",
                List.of(new LearningResourceExtractionResult.Block(
                        "系统调用", "摘要", "## 系统调用流程\n通过 `trap` 指令陷入内核态。",
                        List.of("用户态切换内核态"), List.of("fopen() 封装 open()"),
                        List.of(new LearningResourceExtractionResult.WorkedExample("例 1", "题干", "解析", "答案")),
                        List.of(new LearningResourceExtractionResult.BlockImage("IMG_1", 601L, "内核态切换示意图", 3, 800, 500)),
                        "3-4")));
        task.setAiResult(objectMapper.writeValueAsString(valid));
        ArgumentCaptor<LearningResourceBlock> blockCaptor = ArgumentCaptor.forClass(LearningResourceBlock.class);
        when(blockRepository.save(blockCaptor.capture())).thenAnswer(inv -> {
            LearningResourceBlock b = inv.getArgument(0);
            b.setId(1001L);
            return b;
        });

        LearningResource published = resourceService.publishFromImportTask(task);

        verify(storedFileService).lockForBusinessReference(601L);
        ArgumentCaptor<LearningResourceAsset> linkCaptor = ArgumentCaptor.forClass(LearningResourceAsset.class);
        verify(resourceAssetRepository).save(linkCaptor.capture());
        assertEquals(88L, linkCaptor.getValue().getResourceId());
        assertEquals(601L, linkCaptor.getValue().getStoredFileId());

        when(resourceRepository.findById(88L)).thenReturn(Optional.of(published));
        when(taskRepository.findById(20L)).thenReturn(Optional.of(task));
        when(blockRepository.findByResourceIdOrderBySort(88L)).thenReturn(List.of(blockCaptor.getValue()));

        ResourceVO vo = resourceService.getResourceDetail(88L, new AuthUser(99L, "student", "ROLE_USER", "jti", null));
        assertEquals(1, vo.blocks().size());
        ResourceBlockVO bvo = vo.blocks().get(0);
        assertTrue(bvo.contentMarkdown().contains("trap"));
        assertEquals(1, bvo.workedExamples().size());
        assertEquals("答案", bvo.workedExamples().get(0).answer());
        assertEquals(1, bvo.images().size());
        assertEquals("/api/files/601/download?inline=true", bvo.images().get(0).url());
        assertEquals("内核态切换示意图", bvo.images().get(0).caption());
    }
}
