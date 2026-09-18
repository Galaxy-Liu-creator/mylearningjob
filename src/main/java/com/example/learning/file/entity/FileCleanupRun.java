package com.example.learning.file.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 一次定时清理运行的汇总，不包含任何原始文件名。 */
@Entity
@Table(name = "file_cleanup_run")
@Getter
@Setter
public class FileCleanupRun {

    public enum RunStatus { RUNNING, COMPLETED, COMPLETED_WITH_FAILURES, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dry_run", nullable = false)
    private Boolean dryRun;

    @Enumerated(EnumType.STRING)
    @Column(name = "run_status", nullable = false, length = 30)
    private RunStatus runStatus;

    @Column(name = "lease_owner", nullable = false, length = 100)
    private String leaseOwner;

    @Column(name = "candidate_count", nullable = false)
    private int candidateCount;

    @Column(name = "protected_count", nullable = false)
    private int protectedCount;

    @Column(name = "deleted_count", nullable = false)
    private int deletedCount;

    @Column(name = "failed_count", nullable = false)
    private int failedCount;

    @Column(name = "candidate_bytes", nullable = false)
    private long candidateBytes;

    @Column(name = "protected_bytes", nullable = false)
    private long protectedBytes;

    @Column(name = "reclaimed_bytes", nullable = false)
    private long reclaimedBytes;

    @Column(name = "started_at", nullable = false, updatable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @PrePersist
    void onCreate() {
        startedAt = LocalDateTime.now();
    }
}
