package com.example.learning.security.http;

import com.example.learning.config.AppProperties;
import com.example.learning.config.SecurityConfig;
import com.example.learning.document.controller.DocumentImportController;
import com.example.learning.document.service.DocumentImportService;
import com.example.learning.document.service.PublishImportService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.controller.AdminFileCleanupController;
import com.example.learning.file.controller.AdminStoredFileController;
import com.example.learning.file.controller.FileController;
import com.example.learning.file.controller.PublicFileController;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.resource.controller.LearningResourceController;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.service.LearningResourceService;
import com.example.learning.security.JwtAuthenticationFilter;
import com.example.learning.security.ClientIpResolver;
import com.example.learning.security.JwtTokenProvider;
import com.example.learning.security.RestAccessDeniedHandler;
import com.example.learning.security.RestAuthenticationEntryPoint;
import com.example.learning.security.TokenBlacklist;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.support.TestPrincipals;
import com.example.learning.support.TestResources;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import com.example.learning.user.controller.AuthController;
import com.example.learning.user.service.AuthService;
import com.example.learning.user.service.PasswordResetService;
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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
        AdminStoredFileController.class,
        LearningResourceController.class,
        DocumentImportController.class,
        AuthController.class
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
    private com.example.learning.resource.service.ResourceReadingService resourceReadingService;

    @MockitoBean
    private DocumentImportService documentImportService;

    @MockitoBean
    private PublishImportService publishImportService;

    @MockitoBean
    private SubjectRepository subjectRepository;

    @MockitoBean
    private com.example.learning.document.service.ImportTargetService importTargetService;

    @MockitoBean
    private com.example.learning.document.upload.ImportUploadService importUploadService;

    @MockitoBean
    private TokenBlacklist tokenBlacklist;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private SessionVersionService sessionVersionService;

    @MockitoBean
    private AuthSessionService authSessionService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private com.example.learning.user.service.EmailRegistrationService emailRegistrationService;

    @MockitoBean
    private com.example.learning.user.service.PhoneRegistrationService phoneRegistrationService;

    @MockitoBean
    private com.example.learning.user.service.AccountRegistrationService accountRegistrationService;
    @MockitoBean
    private com.example.learning.user.service.SliderCaptchaService sliderCaptchaService;
    @MockitoBean
    private com.example.learning.user.service.PnvsProperties pnvsProperties;

    @MockitoBean
    private PasswordResetService passwordResetService;

    @MockitoBean
    private ClientIpResolver clientIpResolver;

    @Test
    void registrationCodeIsAnonymousAndLegacyUnverifiedSignupIsRejected() throws Exception {
        org.mockito.Mockito.when(emailRegistrationService.sendCode(org.mockito.ArgumentMatchers.eq("student@example.test"),
                org.mockito.ArgumentMatchers.any())).thenReturn(new com.example.learning.user.dto.RegistrationCodeVO(300, 60));
        mockMvc.perform(post("/api/auth/register/email-code").contentType("application/json")
                .content("{\"email\":\"student@example.test\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.expiresIn").value(300));
        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                .content("{\"username\":\"legacy\",\"password\":\"Synthetic_River#Cloud_49&\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    void sliderEndpointsAreAnonymousAndAccountSignupRequiresProofFields() throws Exception {
        String id = java.util.UUID.randomUUID().toString();
        mockMvc.perform(get("/api/auth/register/options")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phoneRegistrationEnabled").value(false));
        mockMvc.perform(post("/api/auth/register/slider").contentType("application/json")
                .content("{\"requestId\":\"" + id + "\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/register/slider/verify").contentType("application/json")
                .content("{\"requestId\":\"" + id + "\",\"challengeId\":\"" + id + "\",\"offset\":150}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/register/slider/verify").contentType("application/json")
                .content("{\"requestId\":\"" + id + "\",\"challengeId\":\"" + id + "\",\"offset\":999}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/register/account").contentType("application/json")
                .content("{\"username\":\"Scholar49\",\"password\":\"Synthetic_River#Cloud_49&\"}"))
                .andExpect(status().isBadRequest());
        doThrow(new BusinessException(ErrorCode.VERIFY_CODE_INVALID)).when(accountRegistrationService).register(any(), any());
        mockMvc.perform(post("/api/auth/register/account").contentType("application/json").content("""
                {"username":"Scholar49","password":"Synthetic_River#Cloud_49&","requestId":"%s","challengeId":"%s"}
                """.formatted(id, id))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40003));
    }

    @Test
    void phoneRegistrationEndpointsAreAnonymousAndValidateInput() throws Exception {
        String id = java.util.UUID.randomUUID().toString();
        org.mockito.Mockito.when(phoneRegistrationService.sendCode(org.mockito.ArgumentMatchers.eq("13800000000"),
                org.mockito.ArgumentMatchers.any())).thenReturn(new com.example.learning.user.dto.PhoneRegistrationCodeVO(id, 300, 60));
        mockMvc.perform(post("/api/auth/register/phone-code").contentType("application/json")
                .content("{\"phone\":\"13800000000\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationId").value(id));
        mockMvc.perform(post("/api/auth/register/phone-code").contentType("application/json")
                .content("{\"phone\":\"123\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40000));
        mockMvc.perform(post("/api/auth/register/phone").contentType("application/json").content("""
                {"phone":"13800000000","code":"123456","password":"Synthetic_River#Cloud_49&",
                 "username":"Scholar49","requestId":"%s","verificationId":"%s"}
                """.formatted(java.util.UUID.randomUUID(), id)))
                .andExpect(status().isOk());
    }

    @Test
    void anonymousPrivateFileDownloadIsRejectedByProductionSecurityChain() throws Exception {
        mockMvc.perform(get("/api/files/42/download"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(header().string("Content-Security-Policy",
                        "default-src 'self'; script-src 'self'; style-src 'self'; "
                                + "img-src 'self' data:; font-src 'self'; object-src 'none'; "
                                + "base-uri 'self'; frame-ancestors 'none'; form-action 'self'"));
    }

    @Test
    void swaggerUiAllowsOnlyItsRequiredInlineStyles() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(header().string("Content-Security-Policy",
                        "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
                                + "img-src 'self' data:; font-src 'self'; object-src 'none'; "
                                + "base-uri 'self'; frame-ancestors 'none'; form-action 'self'"));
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
    void filePublicationRequiresAdministratorAndReturnsTheControlledPublicRoute() throws Exception {
        when(storedFileService.updatePublication(eq(77L), eq(true), eq("SUBJECT_COVER"), eq(5L),
                eq("approved cover"), any())).thenReturn(new StoredFileService.PublicationResult(
                77L, StoredFile.Visibility.PUBLISHED_PUBLIC, "/api/public/files/77"));
        String body = """
                {"published":true,"referenceType":"SUBJECT_COVER","referenceId":5,"reason":"approved cover"}
                """;

        mockMvc.perform(put("/api/admin/stored-files/77/publication")
                        .contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/admin/stored-files/77/publication")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(16L, "reviewer", "ROLE_REVIEWER"))
                        .contentType("application/json").content(body))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/admin/stored-files/77/publication")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(17L, "admin", "ROLE_ADMIN"))
                        .contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publicUrl").value("/api/public/files/77"));
    }

    @Test
    void filePublicationRejectsMissingBusinessReferenceAndReason() throws Exception {
        mockMvc.perform(put("/api/admin/stored-files/77/publication")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(17L, "admin", "ROLE_ADMIN"))
                        .contentType("application/json")
                        .content("{\"published\":true,\"referenceType\":\"\",\"referenceId\":0,\"reason\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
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
    void disabledRoleChangedAndSessionVersionChangedUsersLoseOldTokensImmediately() throws Exception {
        assertInvalidatedUserToken(31L, "disabled", "ROLE_USER", user -> user.setStatus(0), SESSION_VERSION);
        assertInvalidatedUserToken(32L, "demoted", "ROLE_ADMIN", user -> user.setRole("ROLE_USER"), SESSION_VERSION);
        assertInvalidatedUserToken(33L, "password-changed", "ROLE_USER", user -> { }, SESSION_VERSION + 1);
    }

    @Test
    void mustChangePasswordTokenCannotReachOrdinaryBusinessEndpoints() throws Exception {
        User user = TestPrincipals.persistedUser("reset-admin", "ROLE_ADMIN");
        user.setId(34L);
        user.setMustChangePassword(true);
        when(userRepository.findById(34L)).thenReturn(Optional.of(user));
        when(sessionVersionService.currentVersion(user)).thenReturn(SESSION_VERSION);
        when(authSessionService.isActive("session-34", 34L)).thenReturn(true);
        when(tokenBlacklist.contains(anyString())).thenReturn(false);
        String token = "Bearer " + jwtTokenProvider.createAccessToken(
                34L, "reset-admin", "ROLE_ADMIN", SESSION_VERSION, "session-34");

        mockMvc.perform(get("/api/admin/file-cleanup/control")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    void passwordResetRequestIsAnonymousAndPreserves429Versus503Semantics() throws Exception {
        when(clientIpResolver.resolve(any())).thenReturn("198.51.100.8");
        String body = "{\"email\":\"user@example.com\"}";

        mockMvc.perform(post("/api/auth/password-reset/request")
                        .contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        doThrow(new BusinessException(ErrorCode.TOO_MANY_REQUESTS))
                .when(passwordResetService).request("limited@example.com", "198.51.100.8");
        mockMvc.perform(post("/api/auth/password-reset/request")
                        .contentType("application/json").content("{\"email\":\"limited@example.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42900));

        doThrow(new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE))
                .when(passwordResetService).request("unavailable@example.com", "198.51.100.8");
        mockMvc.perform(post("/api/auth/password-reset/request")
                        .contentType("application/json").content("{\"email\":\"unavailable@example.com\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(50301));
    }

    @Test
    void sessionEndpointsRequireAuthenticationAndUseTheCurrentUserBoundary() throws Exception {
        mockMvc.perform(get("/api/auth/sessions"))
                .andExpect(status().isUnauthorized());

        when(authSessionService.list(21L, "session-21")).thenReturn(java.util.List.of());
        mockMvc.perform(get("/api/auth/sessions")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(21L, "owner", "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
        verify(authSessionService).list(21L, "session-21");

        doThrow(new BusinessException(ErrorCode.FORBIDDEN)).when(authSessionService)
                .revokeOne(21L, "another-users-session");
        mockMvc.perform(delete("/api/auth/sessions/another-users-session")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(21L, "owner", "ROLE_USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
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
        User user = TestPrincipals.persistedUser(username, role);
        user.setId(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(sessionVersionService.currentVersion(any(User.class))).thenReturn(SESSION_VERSION);
        when(authSessionService.isActive("session-" + userId, userId)).thenReturn(true);
        when(tokenBlacklist.contains(anyString())).thenReturn(false);
        return "Bearer " + jwtTokenProvider.createAccessToken(userId, username, role, SESSION_VERSION,
                "session-" + userId);
    }

    private void assertInvalidatedUserToken(long userId, String username, String tokenRole,
                                            java.util.function.Consumer<User> mutate,
                                            long currentVersion) throws Exception {
        User user = TestPrincipals.persistedUser(username, tokenRole);
        user.setId(userId);
        mutate.accept(user);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(sessionVersionService.currentVersion(user)).thenReturn(currentVersion);
        when(authSessionService.isActive("session-" + userId, userId)).thenReturn(true);
        when(tokenBlacklist.contains(anyString())).thenReturn(false);
        String token = "Bearer " + jwtTokenProvider.createAccessToken(
                userId, username, tokenRole, SESSION_VERSION, "session-" + userId);

        mockMvc.perform(get("/api/files/42/download").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    private StoredFile downloadableFile() {
        return TestResources.privateImportDocument(42L);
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
