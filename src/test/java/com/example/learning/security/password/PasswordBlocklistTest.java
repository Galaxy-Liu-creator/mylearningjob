package com.example.learning.security.password;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordBlocklistTest {

    private static final String METADATA = "/security/password-blocklist.properties";
    private static final String HASHES = "/security/password-blocklist-v1.sha256";
    private static final String VALID_METADATA = "version=1\nsource=test\nreviewed-at=2026-08-25\n"
            + "reviewer-role=security-reviewer\nnext-review-at=2026-11-25\n"
            + "rollback-rule=restore-previous-reviewed-version\n";
    private static final String PASSWORD_HASH = "5e884898da28047151d0e56f8dc6292773603d0d6aabbdd62a11ef721d1542d8\n";

    @Test
    void realClasspathListBlocksCommonPasswordAndLeetVariant() {
        PasswordBlocklist blocklist = new PasswordBlocklist();

        assertTrue(blocklist.contains("password"));
        assertTrue(blocklist.contains("P4ssw0rd"));
        assertFalse(blocklist.contains("Unique#Pass_2026"));
    }

    @Test
    void missingMetadataFailsAtStartup() {
        assertThrows(IllegalStateException.class, () -> new PasswordBlocklist(path -> null));
    }

    @Test
    void invalidHashAndEmptyListFailAtStartup() {
        assertThrows(IllegalStateException.class,
                () -> new PasswordBlocklist(resources(VALID_METADATA, "not-a-sha\n")));
        assertThrows(IllegalStateException.class,
                () -> new PasswordBlocklist(resources(VALID_METADATA, "# no values\n")));
    }

    @Test
    void invalidMetadataFailsAtStartup() {
        assertThrows(IllegalStateException.class,
                () -> new PasswordBlocklist(resources("version=2\nsource=test\n", PASSWORD_HASH)));
        assertThrows(IllegalStateException.class,
                () -> new PasswordBlocklist(resources(VALID_METADATA.replace("2026-11-25", "2026-08-24"),
                        PASSWORD_HASH)));
    }

    private PasswordBlocklist.ResourceOpener resources(String metadata, String hashes) {
        Map<String, String> values = Map.of(METADATA, metadata, HASHES, hashes);
        return path -> stream(values.get(path));
    }

    private InputStream stream(String value) {
        return value == null ? null : new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
    }
}
