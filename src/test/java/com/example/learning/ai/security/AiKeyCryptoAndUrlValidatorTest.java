package com.example.learning.ai.security;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.AiProtocol;
import com.example.learning.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiKeyCryptoAndUrlValidatorTest {

    @Test
    void encryptDecryptRoundtripAndMaskingWorkWithoutLeakingPlaintext() {
        AiKeyCrypto crypto = new AiKeyCrypto("test-jwt-secret-must-be-at-least-32-bytes-long");
        String secret = "sk-ant-api03-very-secret-key-9876";

        String cipher1 = crypto.encrypt(secret);
        String cipher2 = crypto.encrypt(secret);

        assertTrue(cipher1.startsWith("v1:"));
        assertNotEquals(cipher1, cipher2, "每次加密应使用随机 IV");
        assertFalse(cipher1.contains(secret));
        assertEquals(secret, crypto.decrypt(cipher1));

        assertEquals("sk-••••••••9876", AiKeyCrypto.maskKey(secret));
        assertEquals("••••••••4c81", AiKeyCrypto.maskKey("key-custom-4c81"));
        assertEquals("••••", AiKeyCrypto.maskKey("abcd"));

        String tampered = cipher1.substring(0, cipher1.length() - 2) + "AA";
        assertThrows(IllegalStateException.class, () -> crypto.decrypt(tampered));
    }

    @Test
    void rejectsWeakEncryptionSecretFailClosed() {
        assertThrows(IllegalStateException.class, () -> new AiKeyCrypto("short"));
        assertThrows(IllegalStateException.class, () -> new AiKeyCrypto(" "));
    }

    @Test
    void blocksPrivateLoopbackMetadataAndMalformedUrls() {
        AiProperties props = new AiProperties();
        props.setAllowPrivateUrls(false);
        AiUrlValidator validator = new AiUrlValidator(props);

        for (String bad : List.of(
                "",
                "ftp://api.openai.com/v1",
                "https://user:pass@api.openai.com/v1",
                "https://api.openai.com/v1?secret=1",
                "https://api.openai.com/v1#frag",
                "http://localhost:8080/v1",
                "http://127.0.0.1:8080/v1",
                "http://169.254.169.254/latest/meta-data",
                "http://172.30.88.3:8080",
                "http://10.0.0.5/v1",
                "http://192.168.1.10/v1",
                "http://100.64.0.1/v1",
                "http://[::1]:8080/v1",
                "http://[::ffff:127.0.0.1]/v1",
                "http://[fc00::1]/v1",
                "http://backend.internal/v1")) {
            assertThrows(BusinessException.class,
                    () -> validator.validateAndNormalizeBaseUrl(bad),
                    "应拒绝非法或内网地址: " + bad);
        }
    }

    @Test
    void identifiesNonPublicIpAddressesAccurately() throws Exception {
        assertTrue(AiUrlValidator.isNonPublicAddress(InetAddress.getByName("172.30.88.3")));
        assertTrue(AiUrlValidator.isNonPublicAddress(InetAddress.getByName("169.254.169.254")));
        assertTrue(AiUrlValidator.isNonPublicAddress(InetAddress.getByName("100.64.10.5")));
        assertFalse(AiUrlValidator.isNonPublicAddress(InetAddress.getByName("8.8.8.8")));
        assertFalse(AiUrlValidator.isNonPublicAddress(InetAddress.getByName("1.1.1.1")));
    }

    @Test
    void resolvesOpenAiAndAnthropicEndpointsConsistently() {
        assertEquals("https://api.openai.com/v1/chat/completions",
                AiUrlValidator.resolveEndpoint("https://api.openai.com/v1", AiProtocol.OPENAI));
        assertEquals("https://api.openai.com/v1/chat/completions",
                AiUrlValidator.resolveEndpoint("https://api.openai.com", AiProtocol.OPENAI));
        assertEquals("https://ark.cn-beijing.volces.com/api/v3/chat/completions",
                AiUrlValidator.resolveEndpoint("https://ark.cn-beijing.volces.com/api/v3", AiProtocol.OPENAI));

        assertEquals("https://api.anthropic.com/v1/messages",
                AiUrlValidator.resolveEndpoint("https://api.anthropic.com", AiProtocol.ANTHROPIC));
        assertEquals("https://api.anthropic.com/v1/messages",
                AiUrlValidator.resolveEndpoint("https://api.anthropic.com/v1", AiProtocol.ANTHROPIC));
    }
}
