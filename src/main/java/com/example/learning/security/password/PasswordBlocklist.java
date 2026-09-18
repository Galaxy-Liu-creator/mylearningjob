package com.example.learning.security.password;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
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
    private static final String METADATA_RESOURCE = "/security/password-blocklist.properties";
    private static final Pattern VERSION = Pattern.compile("^[1-9][0-9]*$");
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
        String leetNormalized = normalizeCommonLeet(lowercase)
                .replace('1', 'i');
        String ambiguousLeetNormalized = normalizeCommonLeet(lowercase)
                // 1、6、9 在品牌词中常分别被用作 l、g、g；保留标准 i 映射作为另一候选。
                .replace('1', 'l')
                .replace('2', 'z')
                .replace('6', 'g')
                .replace('9', 'g');
        Set<String> values = new LinkedHashSet<>();
        values.add(lowercase);
        values.add(leetNormalized);
        values.add(ambiguousLeetNormalized);
        return List.copyOf(values);
    }

    private static String normalizeCommonLeet(String value) {
        return value
                .replace('0', 'o')
                .replace('3', 'e')
                .replace('4', 'a')
                .replace('5', 's')
                .replace('7', 't')
                .replace('8', 'b')
                .replace("#", "")
                .replace("&", "")
                .replace("_", "");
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
        String version = metadata.getProperty("version", "").trim();
        if (!VERSION.matcher(version).matches()
                || metadata.getProperty("source", "").isBlank()
                || metadata.getProperty("reviewed-at", "").isBlank()
                || metadata.getProperty("reviewer-role", "").isBlank()
                || metadata.getProperty("next-review-at", "").isBlank()
                || metadata.getProperty("rollback-rule", "").isBlank()) {
            throw new IllegalStateException("密码阻止名单元数据无效");
        }
        validateReviewDates(metadata);
        String hashResource = "/security/password-blocklist-v" + version + ".sha256";
        try (InputStream stream = resourceOpener.open(hashResource)) {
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

    private void validateReviewDates(Properties metadata) {
        try {
            LocalDate reviewedAt = LocalDate.parse(metadata.getProperty("reviewed-at").trim());
            LocalDate nextReviewAt = LocalDate.parse(metadata.getProperty("next-review-at").trim());
            if (!nextReviewAt.isAfter(reviewedAt)) {
                throw new IllegalStateException("密码阻止名单下次复核日期必须晚于本次复核日期");
            }
        } catch (DateTimeParseException exception) {
            throw new IllegalStateException("密码阻止名单复核日期无效", exception);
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
