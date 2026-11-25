package com.example.learning.file.service;

import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class FileSignatureVerifier {
    private static final Set<String> ZIP_OFFICE_TYPES = Set.of(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation");

    public boolean matches(byte[] bytes, String mediaType) {
        if (bytes == null || bytes.length == 0 || mediaType == null) return false;
        if ("text/plain".equals(mediaType) || "text/markdown".equals(mediaType)) {
            return isPlainText(bytes);
        }
        if (bytes.length < 4) return false;
        return switch (mediaType) {
            case "image/jpeg" -> starts(bytes, 0xFF, 0xD8, 0xFF);
            case "image/png" -> starts(bytes, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
            case "image/gif" -> ascii(bytes, "GIF87a") || ascii(bytes, "GIF89a");
            case "image/webp" -> ascii(bytes, "RIFF") && bytes.length >= 12
                    && new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("WEBP");
            case "application/pdf" -> ascii(bytes, "%PDF-");
            case "application/rtf" -> ascii(bytes, "{\\rtf");
            case "application/msword", "application/vnd.ms-powerpoint" ->
                    starts(bytes, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1);
            default -> ZIP_OFFICE_TYPES.contains(mediaType) && starts(bytes, 0x50, 0x4B, 0x03, 0x04);
        };
    }

    private boolean isPlainText(byte[] bytes) {
        if (ascii(bytes, "%PDF-")
                || starts(bytes, 0x50, 0x4B, 0x03, 0x04)
                || starts(bytes, 0x7F, 0x45, 0x4C, 0x46)
                || starts(bytes, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
                || starts(bytes, 0xFF, 0xD8, 0xFF)
                || starts(bytes, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1)
                || ascii(bytes, "GIF87a")
                || ascii(bytes, "GIF89a")) {
            return false;
        }
        for (byte value : bytes) {
            int unsigned = value & 0xff;
            if (unsigned == 0) return false;
            if (unsigned < 0x09 || (unsigned >= 0x0E && unsigned <= 0x1F)) return false;
        }
        return true;
    }

    private boolean ascii(byte[] bytes, String prefix) {
        return starts(bytes, prefix.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    private boolean starts(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xff) != prefix[i]) return false;
        }
        return true;
    }

    private boolean starts(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) return false;
        }
        return true;
    }
}
