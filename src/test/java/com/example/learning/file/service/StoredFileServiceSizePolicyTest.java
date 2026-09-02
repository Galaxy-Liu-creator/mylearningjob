package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.repository.FileCleanupControlAuditRepository;
import com.example.learning.file.repository.FileCleanupControlRepository;
import com.example.learning.file.repository.FileCleanupItemAuditRepository;
import com.example.learning.file.repository.FileCleanupRunRepository;
import com.example.learning.file.repository.StoredFilePublicationAuditRepository;
import com.example.learning.file.repository.StoredFileRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 上传大小策略：超限时必须给出可操作的拒绝理由（实际大小、上限、拆分引导），
 * 而不是笼统的“文件大小超过限制”——后者会让用户既不知道超了多少，也不知道下一步做什么。
 *
 * 仓库刻意不实现分片上传：超过上限的文件由用户按章节拆分后分别导入。
 * 这些用例锁定该策略的对外契约，避免日后被改回无信息量的错误消息。
 */
class StoredFileServiceSizePolicyTest {

    private static final long MB = 1024L * 1024L;

    private StoredFileService newService() {
        return new StoredFileService(mock(StoredFileRepository.class), mock(FileStorage.class),
                mock(FileSignatureVerifier.class), mock(MalwareScanner.class),
                mock(FileAccessAuthorizer.class), mock(FileReferenceChecker.class),
                mock(StoredFilePublicationAuditRepository.class), mock(FileCleanupControlRepository.class),
                mock(FileCleanupControlAuditRepository.class), mock(FileCleanupRunRepository.class),
                mock(FileCleanupItemAuditRepository.class), new SimpleMeterRegistry());
    }

    @Test
    void importDocumentOverLimitIsRejectedWithActualSizeLimitAndSplitGuidance() {
        StoredFileService service = newService();
        ReflectionTestUtils.setField(service, "maxImportBytes", 20L * MB);
        ReflectionTestUtils.setField(service, "maxDailyBytes", 200L * MB);
        MockMultipartFile upload = new MockMultipartFile("file", "big.pdf", "application/pdf",
                new byte[(int) (20L * MB + 1)]);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.uploadImportDocument(7L, upload));

        assertEquals(ErrorCode.PARAM_ERROR, exception.getErrorCode());
        assertTrue(exception.getMessage().contains("20.0 MB"), "应写明上限，实际为：" + exception.getMessage());
        assertTrue(exception.getMessage().contains("拆分"), "应引导拆分，实际为：" + exception.getMessage());
    }

    @Test
    void importDocumentAtExactLimitPassesTheSizeGate() {
        StoredFileService service = newService();
        ReflectionTestUtils.setField(service, "maxImportBytes", 20L * MB);
        ReflectionTestUtils.setField(service, "maxDailyBytes", 200L * MB);
        // 内容是全零字节，会在随后的类型校验被拒；这里只断言它没有被“大小”闸门拦下。
        MockMultipartFile upload = new MockMultipartFile("file", "exact.pdf", "application/pdf",
                new byte[(int) (20L * MB)]);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.uploadImportDocument(7L, upload));

        assertFalse(exception.getMessage().contains("拆分"),
                "恰好等于上限不应触发大小拒绝，实际为：" + exception.getMessage());
    }

    @Test
    void assistantAttachmentHasItsOwnConfigurableLimit() {
        StoredFileService service = newService();
        ReflectionTestUtils.setField(service, "maxAttachmentBytes", 1L * MB);
        ReflectionTestUtils.setField(service, "maxDailyBytes", 200L * MB);
        MockMultipartFile upload = new MockMultipartFile("file", "note.pdf", "application/pdf",
                new byte[(int) (1L * MB + 1)]);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.uploadAssistantAttachment(7L, upload));

        assertEquals(ErrorCode.PARAM_ERROR, exception.getErrorCode());
        assertTrue(exception.getMessage().contains("1.0 MB"), "应写明该入口自己的上限，实际为：" + exception.getMessage());
    }

    @Test
    void dailyQuotaRejectionStatesTheQuota() {
        StoredFileService service = newService();
        ReflectionTestUtils.setField(service, "maxImportBytes", 20L * MB);
        ReflectionTestUtils.setField(service, "maxDailyBytes", 1L * MB);
        MockMultipartFile upload = new MockMultipartFile("file", "small.pdf", "application/pdf",
                new byte[(int) (1L * MB + 1)]);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.uploadImportDocument(7L, upload));

        assertEquals(ErrorCode.TOO_MANY_REQUESTS, exception.getErrorCode());
        assertTrue(exception.getMessage().contains("1.0 MB"), "应写明每日额度，实际为：" + exception.getMessage());
    }
}
