package com.example.learning.file.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 清理候选的结果；不持久化文件名或存储路径。 */
@Entity
@Table(name = "file_cleanup_item_audit")
@Getter
@Setter
public class FileCleanupItemAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "stored_file_id", nullable = false)
    private Long storedFileId;

    @Column(name = "file_status", nullable = false, length = 20)
    private String fileStatus;

    @Column(name = "expiry_reason", length = 40)
    private String expiryReason;

    @Column(name = "reference_state", nullable = false, length = 40)
    private String referenceState;

    @Column(nullable = false, length = 20)
    private String action;

    @Column(name = "redacted_summary", nullable = false, length = 160)
    private String redactedSummary;

    @Column(name = "error_category", length = 120)
    private String errorCategory;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
