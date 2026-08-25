package com.example.learning.file.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PublicFileControllerTest {

    @Mock
    private StoredFileService storedFileService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new PublicFileController(storedFileService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void publishedImageUsesInlineNoStoreResponse() throws Exception {
        StoredFile file = new StoredFile();
        file.setId(42L);
        file.setOriginalName("公开图片.png");
        file.setDetectedMediaType("image/png");
        file.setSizeBytes(3L);
        when(storedFileService.downloadPublicImage(42L))
                .thenReturn(new StoredFileService.Downloadable(file, new ByteArrayResource(new byte[]{1, 2, 3})));

        mockMvc.perform(get("/api/public/files/42"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("inline")));
    }

    @Test
    void nonPublishedOrUnsafeFilesAreIndistinguishableFromMissingFiles() throws Exception {
        when(storedFileService.downloadPublicImage(42L))
                .thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "文件不存在"));

        mockMvc.perform(get("/api/public/files/42"))
                .andExpect(status().isNotFound());
    }
}
