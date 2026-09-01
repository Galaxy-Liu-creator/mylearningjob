package com.example.learning.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TestDataNamesTest {

    @Test
    void usernameIsUniqueAndFitsThePersistentColumn() {
        String first = TestDataNames.username("very-long-purpose-".repeat(10));
        String second = TestDataNames.username("very-long-purpose-".repeat(10));

        assertThat(first).startsWith("w0-").hasSizeLessThanOrEqualTo(50);
        assertThat(second).startsWith("w0-").hasSizeLessThanOrEqualTo(50);
        assertThat(second).isNotEqualTo(first);
    }
}
