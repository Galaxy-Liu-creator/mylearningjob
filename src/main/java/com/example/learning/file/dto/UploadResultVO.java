package com.example.learning.file.dto;

/**
 * 契约 6.1：{ url: "/upload/2026/06/11/uuid.png", filename }
 */
public record UploadResultVO(String url, String filename) {
}
