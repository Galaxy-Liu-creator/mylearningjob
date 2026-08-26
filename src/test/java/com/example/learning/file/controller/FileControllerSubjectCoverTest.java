package com.example.learning.file.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.AuthUser;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileControllerSubjectCoverTest {

    private final StoredFileService storedFileService = mock(StoredFileService.class);
    private final FileController controller = new FileController(storedFileService);
    private final MockMultipartFile image = new MockMultipartFile("file", "cover.png", "image/png", new byte[]{1});

    @Test
    void subjectCoverSceneRequiresAdministrator() {
        AuthUser ordinary = new AuthUser(2L, "learner", "ROLE_USER", "jti", null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> controller.upload(image, "subject-cover", ordinary));

        assertEquals(ErrorCode.FORBIDDEN, error.getErrorCode());
    }

    @Test
    void administratorUploadStillReturnsOnlyPrivateDownloadRouteAndId() {
        AuthUser admin = new AuthUser(1L, "admin", "ROLE_ADMIN", "jti", null);
        StoredFile stored = new StoredFile();
        stored.setId(42L);
        stored.setOriginalName("cover.png");
        when(storedFileService.uploadImage(eq(admin.id()), any())).thenReturn(stored);

        var result = controller.upload(image, "subject-cover", admin).data();

        assertEquals(42L, result.id());
        assertEquals("/api/files/42/download", result.url());
        verify(storedFileService).uploadImage(eq(admin.id()), any());
    }
}
