package com.example.learning.file.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileSignatureVerifierTest {
    private final FileSignatureVerifier verifier = new FileSignatureVerifier();

    @Test
    void acceptsKnownPassiveSignatures() {
        assertTrue(verifier.matches("%PDF-1.7".getBytes(StandardCharsets.US_ASCII), "application/pdf"));
        assertTrue(verifier.matches(new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0}, "image/jpeg"));
        assertTrue(verifier.matches(new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a}, "image/png"));
    }

    @Test
    void rejectsContentTypeSpoofingAndActiveContent() {
        assertFalse(verifier.matches("<html><script>alert(1)</script>".getBytes(), "image/png"));
        assertFalse(verifier.matches("<svg onload=alert(1)>".getBytes(), "image/svg+xml"));
        assertFalse(verifier.matches("MZ".getBytes(), "application/pdf"));
    }
}
