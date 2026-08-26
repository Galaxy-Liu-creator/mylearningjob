package com.example.learning.security.password;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/**
 * 受版本控制的产品上下文词。它们不是密码或密钥，用于拒绝品牌词及其明显变体作为密码。
 */
@Component
public class PasswordContextTerms {
    static final String RESOURCE_PATH = "security/password-context-terms.properties";

    private final List<String> terms;

    public PasswordContextTerms() {
        this(new ClassPathResource(RESOURCE_PATH));
    }

    PasswordContextTerms(Resource resource) {
        this.terms = load(resource);
    }

    PasswordContextTerms(List<String> terms) {
        this.terms = validateTerms(terms);
    }

    public List<String> terms() {
        return terms;
    }

    static PasswordContextTerms emptyForTests() {
        return new PasswordContextTerms(List.of("test-context-term"));
    }

    private static List<String> load(Resource resource) {
        Properties properties = new Properties();
        try (InputStream input = resource.getInputStream();
             InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException exception) {
            throw new IllegalStateException("密码产品上下文词资源缺失或不可读", exception);
        }
        if (!"1".equals(requireNonBlank(properties, "version"))) {
            throw new IllegalStateException("密码产品上下文词版本不受支持");
        }
        requireNonBlank(properties, "source");
        String reviewedAt = requireNonBlank(properties, "reviewed-at");
        try {
            LocalDate.parse(reviewedAt);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("密码产品上下文词 reviewed-at 格式非法", exception);
        }
        return validateTerms(Arrays.stream(requireNonBlank(properties, "terms").split(","))
                .map(String::trim)
                .toList());
    }

    private static List<String> validateTerms(List<String> values) {
        if (values == null || values.isEmpty()) {
            throw new IllegalStateException("密码产品上下文词不能为空");
        }
        List<String> normalized = values.stream()
                .map(value -> value == null ? "" : value.trim())
                .filter(value -> !value.isEmpty())
                .distinct()
                .toList();
        if (normalized.isEmpty()
                || normalized.stream().anyMatch(value -> PasswordBlocklist.comparisonValues(value).stream()
                .noneMatch(comparison -> comparison.codePointCount(0, comparison.length()) >= 3))) {
            throw new IllegalStateException("密码产品上下文词格式非法");
        }
        return normalized;
    }

    private static String requireNonBlank(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("密码产品上下文词缺少 " + key);
        }
        return value;
    }
}
