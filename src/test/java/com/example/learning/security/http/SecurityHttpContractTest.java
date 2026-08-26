package com.example.learning.security.http;

import com.example.learning.config.AppProperties;
import com.example.learning.config.SecurityConfig;
import com.example.learning.document.controller.DocumentImportController;
import com.example.learning.document.service.DocumentImportService;
import com.example.learning.document.service.PublishImportService;
import com.example.learning.file.controller.AdminFileCleanupController;
import com.example.learning.file.controller.FileController;
import com.example.learning.file.controller.PublicFileController;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.resource.controller.LearningResourceController;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.service.LearningResourceService;
import com.example.learning.security.JwtAuthenticationFilter;
import com.example.learning.security.JwtTokenProvider;
import com.example.learning.security.RestAccessDeniedHandler;
import com.example.learning.security.RestAuthenticationEntryPoint;
import com.example.learning.security.TokenBlacklist;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 真实生产 SecurityConfig 与 JWT 过滤器的最小 HTTP 契约基座。
 *
 * <p>业务服务按边界 mock；认证、会话、角色解析和 URL/方法级授权保持真实，避免用 standalone
 * MockMvc 绕过安全过滤链。</p>
 */
@WebMvcTest(controllers = {
        FileController.class,
        PublicFileController.class,
        AdminFileCleanupController.class,
        LearningResourceController.class,
        DocumentImportController.class
})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JwtTokenProvider.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        SecurityHttpContractTest.JwtTestConfiguration.class
})
class SecurityHttpContractTest {

    private static final long SESSION_VERSION = 3L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private StoredFileService storedFileService;

    @MockitoBean
    private LearningResourceService learningResourceService;

    @MockitoBean
    private DocumentImportService documentImportService;

    @MockitoBean
    private PublishImportService publishImportService;

    @MockitoBean
    private SubjectRepository subjectRepository;

    @MockitoBean
    private TokenBlacklist tokenBlacklist;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private SessionVersionService sessionVersionService;

    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    void anonymousPrivateFileDownloadIsRejectedByProductionSecurityChain() throws Exception {
        mockMvc.perform(get("/api/files/42/download"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void publishedPublicImageRemainsAnonymousAndUsesNonCacheableInlineResponse() throws Exception {
        StoredFile image = downloadableFile();
        image.setPurpose(StoredFile.Purpose.IMAGE);
        image.setOriginalName("subject-cover.png");
        image.setDetectedMediaType("image/png");
        when(storedFileService.downloadPublicImage(77L)).thenReturn(new StoredFileService.Downloadable(image,
                new ByteArrayResource("public-image".getBytes(StandardCharsets.UTF_8))));

        mockMvc.perform(get("/api/public/files/77"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(header().string(HttpHeaders.PRAGMA, "no-cache"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("inline")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; sandbox"));
    }

    @Test
    void activeOwnerTokenReachesPrivateDownloadWithSafeResponseHeaders() throws Exception {
        StoredFile storedFile = downloadableFile();
        when(storedFileService.downloadPrivate(eq(42L), any()))
                .thenReturn(new StoredFileService.Downloadable(storedFile,
                        new ByteArrayResource("safe-content".getBytes(StandardCharsets.UTF_8))));

        mockMvc.perform(get("/api/files/42/download")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(7L, "owner", "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; sandbox"))
                .andExpect(content().bytes("safe-content".getBytes(StandardCharsets.UTF_8)));

        verify(storedFileService).downloadPrivate(eq(42L), any());
    }

    @Test
    void activeRegularUserTokenCannotReadCleanupControl() throws Exception {
        mockMvc.perform(get("/api/admin/file-cleanup/control")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(8L, "student", "ROLE_USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    void activeAdministratorTokenCanReadCleanupControl() throws Exception {
        when(storedFileService.getCleanupControl()).thenReturn(new StoredFileService.CleanupControlView(
                true, LocalDateTime.of(2026, 8, 26, 12, 0), 99L, "批准后的 dry-run 观察"));

        mockMvc.perform(get("/api/admin/file-cleanup/control")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(9L, "admin", "ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.updatedByUserId").value(99));
    }

    @Test
    void revokedOrInactiveSessionTokenIsRejectedBeforeControllerInvocation() throws Exception {
        String token = bearerToken(10L, "revoked", "ROLE_USER");
        when(authSessionService.isActive("session-10", 10L)).thenReturn(false);

        mockMvc.perform(get("/api/files/42/download")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void anonymousResourceDetailIsRejectedByTheSameSecurityChain() throws Exception {
        mockMvc.perform(get("/api/resources/5"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void activeUserReceivesOnlyTheResourceCapabilitiesReturnedByTheServer() throws Exception {
        when(learningResourceService.getResourceDetail(eq(5L), any())).thenReturn(new ResourceVO(
                5L, 2L, null, "已发布资源", "摘要", null,
                false, false, ResourceStatus.PUBLISHED, java.util.List.of(),
                LocalDateTime.of(2026, 8, 26, 12, 0), LocalDateTime.of(2026, 8, 26, 12, 0)));

        mockMvc.perform(get("/api/resources/5")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(11L, "reader", "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canEdit").value(false))
                .andExpect(jsonPath("$.data.canDownloadSource").value(false))
                .andExpect(jsonPath("$.data.sourceStoredFileId").doesNotExist());
    }

    @Test
    void regularUserCannotDeleteResourceButAdministratorCan() throws Exception {
        mockMvc.perform(delete("/api/resources/5")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(12L, "reader", "ROLE_USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mockMvc.perform(delete("/api/resources/5")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(13L, "admin", "ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(learningResourceService).deleteResource(eq(5L), any());
    }

    @Test
    void importPublishingRequiresReviewerOrAdministratorThroughTheSecurityChain() throws Exception {
        mockMvc.perform(post("/api/import-tasks/3/publish"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        mockMvc.perform(post("/api/import-tasks/3/publish")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(14L, "owner", "ROLE_USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mockMvc.perform(post("/api/import-tasks/3/publish")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(15L, "reviewer", "ROLE_REVIEWER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(publishImportService).publishTask(3L, 15L, true);
    }

    private String bearerToken(long userId, String username, String role) {
        User user = new User();
        user.setId(userId);
        user.setUsername(username);
        user.setRole(role);
        user.setStatus(1);
        user.setDeleted(0);
        user.setMustChangePassword(false);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(sessionVersionService.currentVersion(any(User.class))).thenReturn(SESSION_VERSION);
        when(authSessionService.isActive("session-" + userId, userId)).thenReturn(true);
        when(tokenBlacklist.contains(anyString())).thenReturn(false);
        return "Bearer " + jwtTokenProvider.createAccessToken(userId, username, role, SESSION_VERSION,
                "session-" + userId);
    }

    private StoredFile downloadableFile() {
        StoredFile storedFile = new StoredFile();
        storedFile.setId(42L);
        storedFile.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        storedFile.setOriginalName("safe-document.pdf");
        storedFile.setDetectedMediaType("application/pdf");
        storedFile.setSizeBytes(12L);
        return storedFile;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class JwtTestConfiguration {

        @Bean
        AppProperties appProperties() {
            return new AppProperties(
                    new AppProperties.Jwt("security-http-contract-test-key-material-2026-at-least-32-bytes",
                            Duration.ofMinutes(30), Duration.ofDays(7)),
                    null,
                    new AppProperties.Cors("http://localhost:5173"));
        }
    }
}
