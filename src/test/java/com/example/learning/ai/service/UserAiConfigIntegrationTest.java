package com.example.learning.ai.service;

import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.dto.SaveAiProviderRequest;
import com.example.learning.ai.dto.UpdateAiPreferenceRequest;
import com.example.learning.ai.dto.UserAiConfigSnapshotVO;
import com.example.learning.ai.entity.UserAiProvider;
import com.example.learning.ai.repository.UserAiProviderRepository;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "app.jwt.secret=integration-test-jwt-secret-at-least-32-bytes-long",
        "app.ai.api-key=host-env-secret-key-must-never-be-used",
        "app.security.password.pwned-check-enabled=false",
        "app.mail.enabled=false"
})
@Transactional
class UserAiConfigIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired
    private UserAiConfigService aiConfigService;

    @Autowired
    private UserAiProviderRepository providerRepository;

    @Autowired
    private UserRepository userRepository;

    private Long userAId;
    private Long userBId;

    @BeforeEach
    void setUp() {
        userAId = createUser("byokA" + System.nanoTime());
        userBId = createUser("byokB" + System.nanoTime());
    }

    private Long createUser(String username) {
        User u = new User();
        u.setUsername(username);
        u.setPassword("unused-bcrypt-hash");
        u.setRole("ROLE_USER");
        u.setStatus(1);
        return userRepository.save(u).getId();
    }

    @Test
    void storesEncryptedKeyExposesMaskOnlyEnforcesOwnershipAndNeverFallsBackToHostEnvKey() {
        // 1. 未配置个人密钥时，严禁回退宿主 .env AI_API_KEY
        BusinessException missingEx = assertThrows(BusinessException.class,
                () -> aiConfigService.requireActiveTarget(userAId));
        assertEquals(ErrorCode.DATA_NOT_READY, missingEx.getErrorCode());

        // 1b. SSRF 防护在真实 Spring 配置下必须拒绝云元数据与回环地址
        assertThrows(BusinessException.class, () -> aiConfigService.createProvider(userAId, new SaveAiProviderRequest(
                "SSRF Probe", "openai", "http://169.254.169.254/latest", "sk-ssrf", List.of("gpt-4o"), true)));

        // 2. 创建首个供应商（使用标准公网 IPv4 避免本地代理 Fake-IP 干扰，且不触发真实出网请求）
        String rawSecret = "sk-ant-personal-secret-9081";
        UserAiConfigSnapshotVO snap1 = aiConfigService.createProvider(userAId, new SaveAiProviderRequest(
                "Anthropic",
                "anthropic",
                "https://93.184.216.34/",
                rawSecret,
                List.of("claude-3-7-sonnet", "claude-3-5-haiku"),
                true));

        assertEquals(1, snap1.providers().size());
        Long provider1Id = snap1.providers().get(0).id();
        assertEquals("https://93.184.216.34", snap1.providers().get(0).baseUrl());
        assertEquals("sk-••••••••9081", snap1.providers().get(0).apiKeyHint());
        assertEquals(provider1Id, snap1.preference().activeProviderId());
        assertEquals("claude-3-7-sonnet", snap1.preference().activeModel());
        assertEquals("high", snap1.preference().reasoningEffort());

        // 核对库内保存为 AES-GCM 密文
        UserAiProvider stored = providerRepository.findById(provider1Id).orElseThrow();
        assertTrue(stored.getApiKeyEncrypted().startsWith("v1:"));
        assertFalse(stored.getApiKeyEncrypted().contains(rawSecret));

        // 3. 更新供应商且 apiKey 留空时保留原密文；切换思考强度为 极高(xhigh)
        aiConfigService.updateProvider(userAId, provider1Id, new SaveAiProviderRequest(
                "Anthropic Main",
                "anthropic",
                "https://93.184.216.34",
                "",
                List.of("claude-3-5-haiku"),
                true));
        aiConfigService.updatePreference(userAId, new UpdateAiPreferenceRequest(
                provider1Id, "claude-3-5-haiku", "xhigh"));

        AiCallTarget target = aiConfigService.requireActiveTarget(userAId);
        assertEquals(rawSecret, target.apiKey());
        assertEquals("claude-3-5-haiku", target.model());
        assertEquals("xhigh", target.reasoningEffort().code());

        // 4. 跨用户隔离：User B 无法读取/修改/删除 User A 的配置，也无法解析使用
        assertThrows(BusinessException.class, () -> aiConfigService.deleteProvider(userBId, provider1Id));
        assertThrows(BusinessException.class, () -> aiConfigService.requireActiveTarget(userBId));

        // 5. 停用唯一供应商后，激活偏好清零且提问再次 fail-closed
        UserAiConfigSnapshotVO disabledSnap = aiConfigService.toggleProvider(userAId, provider1Id);
        assertNull(disabledSnap.preference().activeProviderId());
        assertThrows(BusinessException.class, () -> aiConfigService.requireActiveTarget(userAId));
    }
}
