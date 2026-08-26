package com.example.learning.security.password;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 版本化本地密码阻止名单。仓库仅保存规范化比较值的 SHA-256，绝不保存名单明文。
 */
@Component
public class PasswordBlocklist {
    private static final String HASH_RESOURCE = "/security/password-blocklist-v1.sha256";
    private static final String METADATA_RESOURCE = "/security/password-blocklist.properties";
    private static final Pattern SHA256 = Pattern.compile("^[0-9a-f]{64}$");

    private final Set<String> hashes;

    public PasswordBlocklist() {
        this(PasswordBlocklist.class::getResourceAsStream);
    }

    /** 供同包测试验证资源缺失、损坏和空名单时的启动失败行为。 */
    PasswordBlocklist(ResourceOpener resourceOpener) {
        this.hashes = load(resourceOpener);
    }

    private PasswordBlocklist(Set<String> hashes) {
        this.hashes = hashes;
    }

    /** 仅供既有纯单元测试保持轻量，不应用于 Spring 运行时。 */
    static PasswordBlocklist emptyForTests() {
        return new PasswordBlocklist(Set.of());
    }

    public boolean contains(String password) {
        return comparisonValues(password).stream().map(this::sha256).anyMatch(hashes::contains);
    }

    public static List<String> comparisonValues(String value) {
        if (value == null) {
            return List.of();
        }
        String lowercase = value.trim().toLowerCase(Locale.ROOT);
        String leetNormalized = lowercase
                .replace('0', 'o')
                .replace('1', 'i')
                .replace('3', 'e')
                .replace('4', 'a')
                .replace('5', 's')
                .replace('7', 't')
                .replace('8', 'b')
                .replace("#", "")
                .replace("&", "")
                .replace("_", "");
        return lowercase.equals(leetNormalized) ? List.of(lowercase) : List.of(lowercase, leetNormalized);
    }

    private Set<String> load(ResourceOpener resourceOpener) {
        Properties metadata = new Properties();
        try (InputStream metadataStream = resourceOpener.open(METADATA_RESOURCE)) {
            if (metadataStream == null) {
                throw new IllegalStateException("密码阻止名单元数据缺失");
            }
            metadata.load(metadataStream);
        } catch (IOException exception) {
            throw new IllegalStateException("密码阻止名单元数据无法读取", exception);
        }
        if (!"1".equals(metadata.getProperty("version"))
                || metadata.getProperty("source", "").isBlank()
                || metadata.getProperty("reviewed-at", "").isBlank()) {
            throw new IllegalStateException("密码阻止名单元数据无效");
        }
        try (InputStream stream = resourceOpener.open(HASH_RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("密码阻止名单缺失");
            }
            Set<String> values = new HashSet<>();
            String content = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            for (String line : content.lines().map(String::trim).filter(line -> !line.isEmpty() && !line.startsWith("#")).toList()) {
                if (!SHA256.matcher(line).matches()) {
                    throw new IllegalStateException("密码阻止名单包含非法摘要");
                }
                values.add(line);
            }
            if (values.isEmpty()) {
                throw new IllegalStateException("密码阻止名单不能为空");
            }
            return Set.copyOf(values);
        } catch (IOException exception) {
            throw new IllegalStateException("密码阻止名单无法读取", exception);
        }
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("无法计算密码阻止名单摘要", exception);
        }
    }

    @FunctionalInterface
    interface ResourceOpener {
        InputStream open(String path);
    }
}
