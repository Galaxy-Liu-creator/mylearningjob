package com.example.learning.document.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.Result;
import com.example.learning.file.dto.UploadResultVO;
import com.example.learning.file.service.FileStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * DocumentUploadController 纯单元测试：直接 new Controller + mock FileStorage，
 * 用 MockMultipartFile 覆盖大小/扩展名校验，不启动 Spring 上下文。
 */
@ExtendWith(MockitoExtension.class)
class DocumentUploadControllerTest {

    @Mock
    private FileStorage fileStorage;

    private DocumentUploadController controller;

    @BeforeEach
    void setUp() {
        controller = new DocumentUploadController(fileStorage);
    }

    private MockMultipartFile file(String fileName, byte[] content) {
        return new MockMultipartFile("file", fileName, "application/octet-stream", content);
    }

    @Test
    void upload_pdf_success_returnsUploadUrlAndFileName() {
        MockMultipartFile pdf = file("讲义.pdf", "pdf-bytes".getBytes(StandardCharsets.UTF_8));
        when(fileStorage.store(pdf)).thenReturn("2026/06/13/uuid.pdf");

        Result<UploadResultVO> result = controller.upload(pdf);

        assertEquals(200, result.code());
        assertNotNull(result.data());
        assertTrue(result.data().url().startsWith("/upload/"), "url 应以 /upload/ 开头");
        assertEquals("/upload/2026/06/13/uuid.pdf", result.data().url());
        assertEquals("讲义.pdf", result.data().filename());
        verify(fileStorage).store(pdf);
    }

    @Test
    void upload_emptyFile_throwsBusinessException() {
        MockMultipartFile empty = file("empty.pdf", new byte[0]);

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.upload(empty));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        verify(fileStorage, never()).store(any());
    }

    @Test
    void upload_fileOver10MB_throwsBusinessException() {
        byte[] oversized = new byte[10 * 1024 * 1024 + 1];
        MockMultipartFile big = file("big.pdf", oversized);

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.upload(big));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        verify(fileStorage, never()).store(any());
    }

    @Test
    void upload_disallowedExtension_throwsBusinessException() {
        MockMultipartFile exe = file("virus.exe", "MZ".getBytes(StandardCharsets.UTF_8));
        BusinessException exeEx = assertThrows(BusinessException.class, () -> controller.upload(exe));
        assertEquals(ErrorCode.PARAM_ERROR, exeEx.getErrorCode());

        MockMultipartFile png = file("image.png", "png-bytes".getBytes(StandardCharsets.UTF_8));
        BusinessException pngEx = assertThrows(BusinessException.class, () -> controller.upload(png));
        assertEquals(ErrorCode.PARAM_ERROR, pngEx.getErrorCode());

        verify(fileStorage, never()).store(any());
    }

    @Test
    void upload_uppercasePdfExtension_allowed() {
        MockMultipartFile upperPdf = file("REPORT.PDF", "pdf-bytes".getBytes(StandardCharsets.UTF_8));
        when(fileStorage.store(upperPdf)).thenReturn("2026/06/13/uuid.pdf");

        Result<UploadResultVO> result = controller.upload(upperPdf);

        assertEquals(200, result.code());
        assertEquals("/upload/2026/06/13/uuid.pdf", result.data().url());
        assertEquals("REPORT.PDF", result.data().filename());
    }
}
