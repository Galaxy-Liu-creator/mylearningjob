package com.example.learning.document.controller;

import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.AuthUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentUploadControllerTest {
    @Mock
    private StoredFileService storedFileService;
    private DocumentUploadController controller;

    @BeforeEach
    void setUp() {
        controller = new DocumentUploadController(storedFileService);
        AuthUser actor = new AuthUser(7L, "alice", "ROLE_USER", "jti", Instant.now().plusSeconds(60), "sid");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(actor, "token", List.of()));
    }

    /**
     * SecurityContextHolder 是 JVM 级、线程绑定的：Gradle 在同一 JVM 顺序执行全部测试，
     * 不清理会把这里的认证泄漏给后续用例，使断言"匿名访问"的测试收到 403 而非 401。
     */
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void upload_returnsProtectedFileReference() {
        MockMultipartFile pdf = new MockMultipartFile("file", "讲义.pdf", "application/pdf", "%PDF-1.7".getBytes());
        StoredFile stored = new StoredFile();
        stored.setId(42L);
        stored.setOriginalName("讲义.pdf");
        when(storedFileService.uploadImportDocument(7L, pdf)).thenReturn(stored);

        var result = controller.upload(pdf);

        assertEquals(42L, result.data().id());
        assertEquals("/api/files/42/download", result.data().url());
        verify(storedFileService).uploadImportDocument(7L, pdf);
    }
}
