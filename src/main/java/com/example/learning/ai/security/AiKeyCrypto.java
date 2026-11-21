package com.example.learning.ai.security;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.config.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 用户个人 AI API 密钥 AES-256-GCM 加密器与掩码尾号工具。
 */
@Component
public class AiKeyCrypto {

    private static final String PREFIX = "v1:";
    private static final String DOMAIN_LABEL = "EliteAcademy:UserAiApiKey:AES-256-GCM:v1";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public AiKeyCrypto(AiProperties aiProperties, AppProperties appProperties) {
        this(resolveMasterMaterial(aiProperties, appProperties));
    }

    public AiKeyCrypto(String rawSecret) {
        if (rawSecret == null || rawSecret.isBlank()
                || rawSecret.getBytes(StandardCharsets.UTF_8).length < 16) {
            throw new IllegalStateException("未配置足够强度的 AI 密钥加密主密钥（JWT_SECRET / AI_KEY_ENCRYPTION_SECRET）");
        }
        this.secretKey = new SecretKeySpec(deriveAesKey(rawSecret), "AES");
    }

    private static String resolveMasterMaterial(AiProperties aiProperties, AppProperties appProperties) {
        String dedicated = aiProperties == null ? null : aiProperties.getKeyEncryptionSecret();
        if (dedicated != null && !dedicated.isBlank()) {
            return dedicated.trim();
        }
        return appProperties != null && appProperties.jwt() != null ? appProperties.jwt().secret() : null;
    }

    private static byte[] deriveAesKey(String material) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(material.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(DOMAIN_LABEL.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("无法初始化 AI 密钥加密算法", e);
        }
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Key 不能为空");
        }
        byte[] iv = new byte[IV_BYTES];
        secureRandom.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.trim().getBytes(StandardCharsets.UTF_8));
            Base64.Encoder encoder = Base64.getEncoder();
            return PREFIX + encoder.encodeToString(iv) + ":" + encoder.encodeToString(ciphertext);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("加密个人 API Key 失败", e);
        }
    }

    public String decrypt(String encoded) {
        if (encoded == null || !encoded.startsWith(PREFIX)) {
            throw new IllegalStateException("个人 API Key 密文格式无效");
        }
        String rest = encoded.substring(PREFIX.length());
        int sep = rest.indexOf(':');
        if (sep <= 0 || sep >= rest.length() - 1) {
            throw new IllegalStateException("个人 API Key 密文已损坏");
        }
        try {
            Base64.Decoder decoder = Base64.getDecoder();
            byte[] iv = decoder.decode(rest.substring(0, sep));
            byte[] ciphertext = decoder.decode(rest.substring(sep + 1));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("解密个人 API Key 失败", e);
        }
    }

    /** 仅保留不可逆掩码与至多末尾 4 位，用于在接口回显。 */
    public static String maskKey(String rawKey) {
        String key = rawKey == null ? "" : rawKey.trim();
        if (key.length() <= 4) {
            return "••••";
        }
        String tail = key.substring(key.length() - 4);
        if (key.length() >= 12 && key.startsWith("sk-")) {
            return "sk-••••••••" + tail;
        }
        return "••••••••" + tail;
    }
}
