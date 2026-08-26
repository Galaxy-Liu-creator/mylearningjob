package com.example.learning.security.password;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordContextTermsTest {

    @Test
    void loadsVersionedClasspathTerms() {
        PasswordContextTerms terms = new PasswordContextTerms();

        assertEquals(true, terms.terms().contains("Learning"));
        assertEquals(true, terms.terms().contains("EliteAcademy"));
    }

    @Test
    void rejectsMissingMetadataAndEmptyTerms() {
        assertThrows(IllegalStateException.class,
                () -> new PasswordContextTerms(new ByteArrayResource("terms=Learning".getBytes())));
        assertThrows(IllegalStateException.class,
                () -> new PasswordContextTerms(new ByteArrayResource(("version=1\nsource=test\nreviewed-at=2026-08-26\nterms=\n").getBytes())));
    }
}
