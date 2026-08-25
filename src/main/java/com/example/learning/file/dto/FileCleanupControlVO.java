package com.example.learning.file.dto;

import java.time.LocalDateTime;

public record FileCleanupControlVO(boolean enabled, LocalDateTime updatedAt, Long updatedByUserId, String reason) {
}
