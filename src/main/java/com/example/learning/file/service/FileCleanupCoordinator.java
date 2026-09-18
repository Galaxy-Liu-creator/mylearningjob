package com.example.learning.file.service;

import com.example.learning.file.entity.FileCleanupRun;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class FileCleanupCoordinator {
    private final StoredFileRepository repository;
    private final FileCleanupLeaseManager leaseManager;
    private final FileCleanupItemProcessor itemProcessor;
    private final FileCleanupAuditService auditService;
    private final FileCleanupRunService runService;
    private final MeterRegistry meterRegistry;
    private final boolean dryRun;
    private final int batchSize;
    private final Duration leaseDuration;
    private final String leaseOwner;

    public FileCleanupCoordinator(StoredFileRepository repository,
                                  FileCleanupLeaseManager leaseManager,
                                  FileCleanupItemProcessor itemProcessor,
                                  FileCleanupAuditService auditService,
                                  FileCleanupRunService runService,
                                  MeterRegistry meterRegistry,
                                  @Value("${app.upload.cleanup.dry-run:true}") boolean dryRun,
                                  @Value("${app.upload.cleanup.batch-size:50}") int batchSize,
                                  @Value("${app.upload.cleanup.lease-seconds:300}") long leaseSeconds,
                                  @Value("${app.upload.cleanup.instance-id:}") String configuredOwner) {
        this.repository = repository;
        this.leaseManager = leaseManager;
        this.itemProcessor = itemProcessor;
        this.auditService = auditService;
        this.runService = runService;
        this.meterRegistry = meterRegistry;
        this.dryRun = dryRun;
        this.batchSize = Math.max(1, Math.min(batchSize, 200));
        this.leaseDuration = Duration.ofSeconds(Math.max(30, leaseSeconds));
        String ownerPrefix = configuredOwner == null || configuredOwner.isBlank()
                ? "cleanup"
                : configuredOwner.trim();
        this.leaseOwner = ownerPrefix + "-" + ProcessHandle.current().pid() + "-" + UUID.randomUUID();
        if (this.leaseOwner.length() > 100) {
            throw new IllegalArgumentException("文件清理实例标识不得超过 100 字符");
        }
    }

    String leaseOwner() {
        return leaseOwner;
    }

    @Scheduled(cron = "${app.upload.cleanup.cron:0 30 3 * * *}")
    public void cleanupExpired() {
        if (!leaseManager.tryAcquire(leaseOwner, leaseDuration)) {
            meterRegistry.counter("security.file_cleanup.lease", "outcome", "contended").increment();
            return;
        }
        meterRegistry.counter("security.file_cleanup.lease", "outcome", "acquired").increment();

        Long runId = null;
        MutableStats stats = new MutableStats();
        FileCleanupRun.RunStatus status = FileCleanupRun.RunStatus.FAILED;
        try {
            runId = runService.start(dryRun, leaseOwner);
            LocalDateTime cutoff = LocalDateTime.now();
            LocalDateTime lastExpiresAt = null;
            long lastId = 0L;
            while (true) {
                requireRenewedLease();
                List<StoredFile> candidates = repository.findNextExpired(
                        List.of(StoredFile.Status.QUARANTINED, StoredFile.Status.REJECTED, StoredFile.Status.SAFE),
                        cutoff, lastExpiresAt, lastId, PageRequest.of(0, batchSize));
                if (candidates.isEmpty()) break;

                for (StoredFile candidate : candidates) {
                    lastExpiresAt = candidate.getExpiresAt();
                    lastId = candidate.getId();
                    requireActiveLease();
                    stats.candidate(candidate.getSizeBytes());
                    try {
                        stats.accept(itemProcessor.process(runId, candidate.getId(), cutoff, dryRun));
                    } catch (RuntimeException exception) {
                        auditService.record(runId, candidate, "NOT_EVALUATED", "FAILED",
                                exception.getClass().getSimpleName());
                        stats.failed();
                    }
                }
                if (candidates.size() < batchSize) break;
            }
            status = stats.failed == 0
                    ? FileCleanupRun.RunStatus.COMPLETED
                    : FileCleanupRun.RunStatus.COMPLETED_WITH_FAILURES;
        } catch (RuntimeException exception) {
            stats.failed();
            status = FileCleanupRun.RunStatus.FAILED;
            meterRegistry.counter("security.file_cleanup.system_failures",
                    "error", exception.getClass().getSimpleName()).increment();
            log.error("security_audit=file_cleanup_run_failed errorType={}",
                    exception.getClass().getSimpleName());
        } finally {
            try {
                if (runId != null) {
                    runService.finish(runId, status, stats.snapshot());
                }
            } finally {
                if (!leaseManager.release(leaseOwner)) {
                    meterRegistry.counter("security.file_cleanup.lease", "outcome", "release_not_owned").increment();
                }
            }
        }
    }

    private void requireRenewedLease() {
        if (!leaseManager.renew(leaseOwner, leaseDuration)) {
            meterRegistry.counter("security.file_cleanup.lease", "outcome", "renew_failed").increment();
            throw new CleanupLeaseLostException();
        }
    }

    private void requireActiveLease() {
        if (!leaseManager.isActive(leaseOwner)) {
            meterRegistry.counter("security.file_cleanup.lease", "outcome", "lost").increment();
            throw new CleanupLeaseLostException();
        }
    }

    private static final class CleanupLeaseLostException extends RuntimeException {
    }

    private static final class MutableStats {
        private int candidates;
        private int protectedCount;
        private int deleted;
        private int failed;
        private long candidateBytes;
        private long protectedBytes;
        private long reclaimedBytes;

        void candidate(long bytes) { candidates++; candidateBytes += bytes; }
        void failed() { failed++; }

        void accept(FileCleanupItemProcessor.ItemResult result) {
            switch (result.outcome()) {
                case PROTECTED -> { protectedCount++; protectedBytes += result.bytes(); }
                case DELETED -> { deleted++; reclaimedBytes += result.bytes(); }
                case FAILED -> failed++;
                case STALE, DRY_RUN -> { }
            }
        }

        FileCleanupRunService.CleanupStats snapshot() {
            return new FileCleanupRunService.CleanupStats(candidates, protectedCount, deleted, failed,
                    candidateBytes, protectedBytes, reclaimedBytes);
        }
    }
}
