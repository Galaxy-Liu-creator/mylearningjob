package com.example.learning.file.service;

import com.example.learning.file.entity.FileCleanupItemAudit;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.FileCleanupItemAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FileCleanupAuditService {
    private final FileCleanupItemAuditRepository repository;

    @Transactional
    public void record(Long runId, StoredFile file, String referenceState, String action, String errorCategory) {
        FileCleanupItemAudit audit = new FileCleanupItemAudit();
        audit.setRunId(runId);
        audit.setStoredFileId(file.getId());
        audit.setFileStatus(file.getStatus().name());
        audit.setExpiryReason(file.getExpiryReason() == null ? null : file.getExpiryReason().name());
        audit.setReferenceState(referenceState);
        audit.setAction(action);
        audit.setRedactedSummary("purpose=" + file.getPurpose().name() + ";sizeBucket="
                + sizeBucket(file.getSizeBytes()));
        audit.setErrorCategory(errorCategory);
        repository.save(audit);
    }

    private String sizeBucket(long bytes) {
        if (bytes < 1_024L * 1_024L) return "lt1MiB";
        if (bytes < 10L * 1_024L * 1_024L) return "1to10MiB";
        return "gte10MiB";
    }

}
