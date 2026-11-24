package com.example.learning.document.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.document.entity.DocumentImportAsset;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportAssetRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.file.service.FileStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentImportServiceAssetResolutionTest {

    @Mock DocumentImportTaskRepository taskRepository;
    @Mock DocumentChunkRepository chunkRepository;
    @Mock DocumentImportAssetRepository assetRepository;
    @Mock DocumentParserService parserService;
    @Mock AiExtractionService aiExtractionService;
    @Mock StoredFileService storedFileService;
    @Mock FileStorage fileStorage;
    @Mock ImportTaskAuditService auditService;

    private DocumentImportService service() {
        return new DocumentImportService(
                taskRepository, chunkRepository, parserService,
                aiExtractionService, new ObjectMapper(), Runnable::run,
                storedFileService, fileStorage, auditService, assetRepository);
    }

    @Test
    void keepsAssetOnlyInMatchingPageRangeBlockAndStripsInvalidInlineMarkers() {
        DocumentImportAsset img5 = new DocumentImportAsset();
        img5.setTaskId(7L);
        img5.setAssetKey("IMG_5");
        img5.setStoredFileId(61L);
        img5.setPageNo(51);
        img5.setWidth(318);
        img5.setHeight(353);

        when(assetRepository.findByTaskIdOrderByIdAsc(7L)).thenReturn(List.of(img5));

        LearningResourceExtractionResult.Block wrongBlock = new LearningResourceExtractionResult.Block();
        wrongBlock.setTitle("生产者-消费者问题");
        wrongBlock.setPageRange("38-41");
        wrongBlock.setContentMarkdown("说明文字\n\n[[图:IMG_5]]\n\n[[图:IMG_99]]\n\n后续文字");
        wrongBlock.setImages(List.of(
                new LearningResourceExtractionResult.BlockImage("IMG_5", null, "管程的示意图", null, null, null)
        ));

        LearningResourceExtractionResult.Block rightBlock = new LearningResourceExtractionResult.Block();
        rightBlock.setTitle("管程的基本概念");
        rightBlock.setPageRange("50-52");
        rightBlock.setContentMarkdown("### 管程定义\n\n[[图:IMG_5]]\n\n[[FIG:IMG_88]]\n\n### 管程特征");
        rightBlock.setImages(List.of(
                new LearningResourceExtractionResult.BlockImage("IMG_5", null, "管程的示意图", null, null, null)
        ));

        LearningResourceExtractionResult result = new LearningResourceExtractionResult();
        result.setBlocks(List.of(wrongBlock, rightBlock));

        service().resolveResourceAssets(7L, result);

        // IMG_5 (page 51) 只归属 50-52 的 rightBlock，从 38-41 的 wrongBlock 中剔除并清理其正文占位符
        assertTrue(wrongBlock.getImages().isEmpty());
        assertFalse(wrongBlock.getContentMarkdown().contains("IMG_5"));
        assertFalse(wrongBlock.getContentMarkdown().contains("IMG_99"));
        assertTrue(wrongBlock.getContentMarkdown().contains("说明文字"));
        assertTrue(wrongBlock.getContentMarkdown().contains("后续文字"));

        assertEquals(1, rightBlock.getImages().size());
        assertEquals(61L, rightBlock.getImages().get(0).getStoredFileId());
        assertTrue(rightBlock.getContentMarkdown().contains("[[图:IMG_5]]"));
        assertFalse(rightBlock.getContentMarkdown().contains("IMG_88"));
    }
}
