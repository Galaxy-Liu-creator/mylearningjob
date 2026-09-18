package com.example.learning.file.service;

import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class FileCleanupItemProcessor {
    private static final Set<StoredFile.Status> CLEANABLE_STATUSES = EnumSet.of(
            StoredFile.Status.QUARANTINED, StoredFile.Status.REJECTED, StoredFile.Status.SAFE);

    private final StoredFileRepository repository;
    private final FileStorage storage;
    private final FileReferenceChecker referenceChecker;
    private final FileCleanupAuditService auditService;

    @Transactional
    public ItemResult process(Long runId, Long storedFileId, LocalDateTime cutoff, boolean dryRun) {
        StoredFile file = repository.findByIdForUpdate(storedFileId)
                .orElseThrow(() -> new IllegalStateException("清理候选文件不存在"));
        long bytes = file.getSizeBytes();
        if (!CLEANABLE_STATUSES.contains(file.getStatus())
                || file.getExpiresAt() == null
                || !file.getExpiresAt().isBefore(cutoff)) {
            auditService.record(runId, file, "NOT_EVALUATED", "SKIPPED_STALE", null);
            return new ItemResult(Outcome.STALE, bytes);
        }

        FileReferenceChecker.ReferenceState referenceState = referenceChecker.referenceState(file.getId());
        if (referenceState != FileReferenceChecker.ReferenceState.NONE) {
            auditService.record(runId, file, referenceState.name(), "PROTECTED", null);
            return new ItemResult(Outcome.PROTECTED, bytes);
        }
        if (dryRun) {
            auditService.record(runId, file, referenceState.name(), "DRY_RUN", null);
            return new ItemResult(Outcome.DRY_RUN, bytes);
        }

        try {
            storage.delete(file.getStorageKey());
        } catch (RuntimeException exception) {
            auditService.record(runId, file, referenceState.name(), "FAILED",
                    exception.getClass().getSimpleName());
            return new ItemResult(Outcome.FAILED, bytes);
        }
        file.setStatus(StoredFile.Status.DELETED);
        repository.saveAndFlush(file);
        auditService.record(runId, file, referenceState.name(), "DELETED", null);
        return new ItemResult(Outcome.DELETED, bytes);
    }

    public enum Outcome { STALE, PROTECTED, DRY_RUN, DELETED, FAILED }

    public record ItemResult(Outcome outcome, long bytes) {
    }
}
