package com.example.learning.ai.controller;

import com.example.learning.ai.dto.UserAiConfigSnapshotVO;
import com.example.learning.ai.dto.UserAiPreferenceVO;
import com.example.learning.ai.dto.UserAiProviderVO;
import com.example.learning.ai.service.UserAiConfigService;
import com.example.learning.assistant.controller.AssistantController;
import com.example.learning.assistant.service.AssistantService;
import com.example.learning.config.AppProperties;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import com.example.learning.config.SecurityConfig;
import com.example.learning.security.JwtAuthenticationFilter;
import com.example.learning.security.JwtTokenProvider;
import com.example.learning.security.RestAccessDeniedHandler;
import com.example.learning.security.RestAuthenticationEntryPoint;
import com.example.learning.security.TokenBlacklist;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {UserAiConfigController.class, AssistantController.class}, properties = "app.jwt.secret=contract-test-secret-key-at-least-32-bytes")
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        JwtTokenProvider.class,
        AiSecurityContractTest.TestConfig.class
})
class AiSecurityContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private UserAiConfigService userAiConfigService;

    @MockitoBean
    private AssistantService assistantService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private TokenBlacklist tokenBlacklist;

    @MockitoBean
    private SessionVersionService sessionVersionService;

    @MockitoBean
    private AuthSessionService authSessionService;

    @TestConfiguration
    static class TestConfig {
        @Bean
        AppProperties appProperties() {
            return new AppProperties(
                    new AppProperties.Jwt("contract-test-secret-key-at-least-32-bytes",
                            Duration.ofMinutes(30), Duration.ofDays(7)),
                    new AppProperties.Upload("./upload", "/upload"),
                    new AppProperties.Cors("http://localhost:5173"));
        }
    }

    private String validTokenFor(long userId) {
        User u = new User();
        u.setId(userId);
        u.setUsername("student" + userId);
        u.setRole("ROLE_USER");
        u.setStatus(1);
        u.setDeleted(0);
        u.setSessionVersion(1L);
        u.setMustChangePassword(false);
        when(userRepository.findById(userId)).thenReturn(Optional.of(u));
        when(sessionVersionService.currentVersion(u)).thenReturn(1L);
        when(authSessionService.isActive("sid-1", userId)).thenReturn(true);
        when(tokenBlacklist.contains(any())).thenReturn(false);
        return jwtTokenProvider.createAccessToken(userId, u.getUsername(), u.getRole(), 1L, "sid-1");
    }

    @Test
    void anonymousRequestsAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/ai/providers"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/ai/providers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedProviderCreateReturnsMaskedHintWithoutSecret() throws Exception {
        String token = validTokenFor(42L);
        UserAiConfigSnapshotVO snap = new UserAiConfigSnapshotVO(
                List.of(new UserAiProviderVO(1L, "DeepSeek", "openai", "https://api.deepseek.com/v1",
                        "sk-••••••••9988", List.of("deepseek-chat"), true, null, null, LocalDateTime.now())),
                new UserAiPreferenceVO(1L, "deepseek-chat", "high"));
        when(userAiConfigService.createProvider(eq(42L), any())).thenReturn(snap);

        mockMvc.perform(post("/api/ai/providers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "DeepSeek",
                                  "protocol": "openai",
                                  "baseUrl": "https://api.deepseek.com/v1",
                                  "apiKey": "sk-raw-secret-key-9988",
                                  "models": ["deepseek-chat"]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.providers[0].apiKeyHint").value("sk-••••••••9988"))
                .andExpect(content().string(not(containsString("sk-raw-secret-key"))));
    }

    @Test
    void assistantSseAsyncDispatchCompletesWithoutAccessDeniedWhileAnonymousIsRejected() throws Exception {
        mockMvc.perform(post("/api/subjects/1/assistant/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"hello","history":[],"attachmentIds":[]}
                                """))
                .andExpect(status().isUnauthorized());

        String token = validTokenFor(42L);
        when(assistantService.ask(eq(42L), eq(1L), any())).thenReturn(Flux.just(
                ServerSentEvent.<String>builder().event("error").data("请先配置个人 API 密钥").build()
        ));

        MvcResult asyncResult = mockMvc.perform(post("/api/subjects/1/assistant/ask")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"hello","history":[],"attachmentIds":[]}
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult completed = mockMvc.perform(asyncDispatch(asyncResult))
                .andExpect(status().isOk())
                .andReturn();
        String sseBody = completed.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(
                sseBody.contains("event:error") && sseBody.contains("请先配置个人 API 密钥"),
                "Unexpected SSE payload: " + sseBody);
    }
}
