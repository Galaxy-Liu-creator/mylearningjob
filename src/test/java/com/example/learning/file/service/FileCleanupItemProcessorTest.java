package com.example.learning.file.service;

import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileCleanupItemProcessorTest {
    @Mock private StoredFileRepository repository;
    @Mock private FileStorage storage;
    @Mock private FileReferenceChecker referenceChecker;
    @Mock private FileCleanupAuditService auditService;

    private FileCleanupItemProcessor processor;
    private LocalDateTime cutoff;

    @BeforeEach
    void setUp() {
        processor = new FileCleanupItemProcessor(repository, storage, referenceChecker, auditService);
        cutoff = LocalDateTime.now();
    }

    @Test
    void locksAndDeletesOnlyAnExpiredUnreferencedFile() {
        StoredFile file = expiredFile();
        when(repository.findByIdForUpdate(11L)).thenReturn(Optional.of(file));
        when(referenceChecker.referenceState(11L)).thenReturn(FileReferenceChecker.ReferenceState.NONE);

        FileCleanupItemProcessor.ItemResult result = processor.process(7L, 11L, cutoff, false);

        assertEquals(FileCleanupItemProcessor.Outcome.DELETED, result.outcome());
        assertEquals(StoredFile.Status.DELETED, file.getStatus());
        verify(storage).delete("import/11");
        verify(repository).saveAndFlush(file);
        verify(auditService).record(7L, file, "NONE", "DELETED", null);
    }

    @Test
    void protectsAFileWhenAReferenceAppearsAfterCandidateSelection() {
        StoredFile file = expiredFile();
        when(repository.findByIdForUpdate(11L)).thenReturn(Optional.of(file));
        when(referenceChecker.referenceState(11L)).thenReturn(FileReferenceChecker.ReferenceState.DOCUMENT_IMPORT_TASK);

        FileCleanupItemProcessor.ItemResult result = processor.process(7L, 11L, cutoff, false);

        assertEquals(FileCleanupItemProcessor.Outcome.PROTECTED, result.outcome());
        verify(storage, never()).delete(any());
        verify(auditService).record(7L, file, "DOCUMENT_IMPORT_TASK", "PROTECTED", null);
    }

    @Test
    void dryRunNeverDeletesTheObjectOrMetadata() {
        StoredFile file = expiredFile();
        when(repository.findByIdForUpdate(11L)).thenReturn(Optional.of(file));
        when(referenceChecker.referenceState(11L)).thenReturn(FileReferenceChecker.ReferenceState.NONE);

        FileCleanupItemProcessor.ItemResult result = processor.process(7L, 11L, cutoff, true);

        assertEquals(FileCleanupItemProcessor.Outcome.DRY_RUN, result.outcome());
        assertEquals(StoredFile.Status.SAFE, file.getStatus());
        verify(storage, never()).delete(any());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void storageFailureIsAuditedAndLeavesMetadataRetryable() {
        StoredFile file = expiredFile();
        when(repository.findByIdForUpdate(11L)).thenReturn(Optional.of(file));
        when(referenceChecker.referenceState(11L)).thenReturn(FileReferenceChecker.ReferenceState.NONE);
        doThrow(new IllegalStateException("storage unavailable")).when(storage).delete("import/11");

        FileCleanupItemProcessor.ItemResult result = processor.process(7L, 11L, cutoff, false);

        assertEquals(FileCleanupItemProcessor.Outcome.FAILED, result.outcome());
        assertEquals(StoredFile.Status.SAFE, file.getStatus());
        verify(repository, never()).saveAndFlush(any());
        verify(auditService).record(7L, file, "NONE", "FAILED", "IllegalStateException");
    }

    @Test
    void retryConvergesAfterStorageDeleteSucceededButDatabaseFlushFailed() {
        StoredFile firstAttempt = expiredFile();
        StoredFile retryAttempt = expiredFile();
        when(repository.findByIdForUpdate(11L)).thenReturn(Optional.of(firstAttempt), Optional.of(retryAttempt));
        when(referenceChecker.referenceState(11L)).thenReturn(FileReferenceChecker.ReferenceState.NONE);
        when(repository.saveAndFlush(firstAttempt)).thenThrow(new IllegalStateException("database unavailable"));
        when(repository.saveAndFlush(retryAttempt)).thenReturn(retryAttempt);

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> processor.process(7L, 11L, cutoff, false));
        FileCleanupItemProcessor.ItemResult retry = processor.process(8L, 11L, cutoff, false);

        assertEquals(FileCleanupItemProcessor.Outcome.DELETED, retry.outcome());
        verify(storage, org.mockito.Mockito.times(2)).delete("import/11");
        verify(auditService).record(8L, retryAttempt, "NONE", "DELETED", null);
    }

    @Test
    void staleCandidateIsRecheckedUnderTheRowLock() {
        StoredFile file = expiredFile();
        file.setExpiresAt(cutoff.plusMinutes(1));
        when(repository.findByIdForUpdate(11L)).thenReturn(Optional.of(file));

        FileCleanupItemProcessor.ItemResult result = processor.process(7L, 11L, cutoff, false);

        assertEquals(FileCleanupItemProcessor.Outcome.STALE, result.outcome());
        verify(referenceChecker, never()).referenceState(any());
        verify(storage, never()).delete(any());
    }

    private StoredFile expiredFile() {
        StoredFile file = new StoredFile();
        file.setId(11L);
        file.setOwnerUserId(3L);
        file.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        file.setStorageKey("import/11");
        file.setDetectedMediaType("application/pdf");
        file.setSizeBytes(4096L);
        file.setSha256("0".repeat(64));
        file.setStatus(StoredFile.Status.SAFE);
        file.setExpiresAt(cutoff.minusMinutes(1));
        file.setExpiryReason(StoredFile.ExpiryReason.TEMPORARY_IMPORT);
        return file;
    }
}
