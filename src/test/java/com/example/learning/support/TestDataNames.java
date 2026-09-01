package com.example.learning.support;

import java.util.Locale;
import java.util.UUID;

/** 测试写入的唯一命名约定，避免长期测试库内跨类碰撞。 */
public final class TestDataNames {

    private static final int USERNAME_MAX_LENGTH = 50;
    private static final int UNIQUE_SUFFIX_LENGTH = 12;

    private TestDataNames() {
    }

    public static String username(String purpose) {
        String normalized = purpose == null ? "data" : purpose.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String purposePart = normalized.isBlank() ? "data" : normalized;
        int maxPurposeLength = USERNAME_MAX_LENGTH - "w0--".length() - UNIQUE_SUFFIX_LENGTH;
        purposePart = purposePart.substring(0, Math.min(purposePart.length(), maxPurposeLength));
        String prefix = "w0-" + purposePart + "-";
        int suffixLength = Math.min(USERNAME_MAX_LENGTH - prefix.length(), suffix.length());
        return prefix + suffix.substring(0, suffixLength);
    }
}
