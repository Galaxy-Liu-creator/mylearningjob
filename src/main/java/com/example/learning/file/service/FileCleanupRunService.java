package com.example.learning.file.service;

import com.example.learning.file.entity.FileCleanupRun;
import com.example.learning.file.repository.FileCleanupRunRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class FileCleanupRunService {
    private final FileCleanupRunRepository repository;
    private final MeterRegistry meterRegistry;

    @Transactional
    public Long start(boolean dryRun, String leaseOwner) {
        FileCleanupRun run = new FileCleanupRun();
        run.setDryRun(dryRun);
        run.setLeaseOwner(leaseOwner);
        run.setRunStatus(FileCleanupRun.RunStatus.RUNNING);
        return repository.save(run).getId();
    }

    @Transactional
    public void finish(Long runId, FileCleanupRun.RunStatus status, CleanupStats stats) {
        FileCleanupRun run = repository.findById(runId)
                .orElseThrow(() -> new IllegalStateException("文件清理运行记录缺失"));
        run.setRunStatus(status);
        run.setCandidateCount(stats.candidates());
        run.setProtectedCount(stats.protectedCount());
        run.setDeletedCount(stats.deleted());
        run.setFailedCount(stats.failed());
        run.setCandidateBytes(stats.candidateBytes());
        run.setProtectedBytes(stats.protectedBytes());
        run.setReclaimedBytes(stats.reclaimedBytes());
        run.setFinishedAt(LocalDateTime.now());
        repository.save(run);

        meterRegistry.counter("security.file_cleanup.runs", "status", status.name()).increment();
        meterRegistry.counter("security.file_cleanup.candidates").increment(stats.candidates());
        meterRegistry.counter("security.file_cleanup.protected").increment(stats.protectedCount());
        meterRegistry.counter("security.file_cleanup.deleted").increment(stats.deleted());
        meterRegistry.counter("security.file_cleanup.failed").increment(stats.failed());
        meterRegistry.counter("security.file_cleanup.candidate_bytes").increment(stats.candidateBytes());
        meterRegistry.counter("security.file_cleanup.protected_bytes").increment(stats.protectedBytes());
        meterRegistry.counter("security.file_cleanup.reclaimed_bytes").increment(stats.reclaimedBytes());
    }

    public record CleanupStats(int candidates, int protectedCount, int deleted, int failed,
                               long candidateBytes, long protectedBytes, long reclaimedBytes) {
    }
}
