package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.FileCleanupItemAudit;
import com.example.learning.file.entity.FileCleanupRun;
import com.example.learning.file.repository.FileCleanupControlAuditRepository;
import com.example.learning.file.repository.FileCleanupControlRepository;
import com.example.learning.file.repository.FileCleanupItemAuditRepository;
import com.example.learning.file.repository.FileCleanupRunRepository;
import com.example.learning.file.repository.StoredFilePublicationAuditRepository;
import com.example.learning.file.repository.StoredFileRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StoredFileServiceCleanupReportTest {

    private final FileCleanupRunRepository cleanupRunRepository = mock(FileCleanupRunRepository.class);
    private final FileCleanupItemAuditRepository cleanupItemAuditRepository = mock(FileCleanupItemAuditRepository.class);
    private final StoredFileService service = new StoredFileService(
            mock(StoredFileRepository.class),
            mock(FileStorage.class),
            mock(FileSignatureVerifier.class),
            mock(MalwareScanner.class),
            mock(FileAccessAuthorizer.class),

            mock(StoredFilePublicationAuditRepository.class),
            mock(FileCleanupControlRepository.class),
            mock(FileCleanupControlAuditRepository.class),
            cleanupRunRepository,
            cleanupItemAuditRepository,
            mock(MeterRegistry.class));

    @Test
    void cleanupRunReportIsBoundedAndContainsOnlySummaryFields() {
        FileCleanupRun run = new FileCleanupRun();
        run.setId(7L);
        run.setDryRun(true);
        run.setRunStatus(FileCleanupRun.RunStatus.COMPLETED);
        run.setCandidateCount(4);
        run.setProtectedCount(2);
        run.setDeletedCount(0);
        run.setFailedCount(1);
        run.setCandidateBytes(400L);
        run.setProtectedBytes(200L);
        run.setReclaimedBytes(0L);
        run.setStartedAt(LocalDateTime.of(2026, 8, 26, 10, 0));
        run.setFinishedAt(LocalDateTime.of(2026, 8, 26, 10, 1));
        when(cleanupRunRepository.findByOrderByStartedAtDescIdDesc(any())).thenReturn(List.of(run));

        var report = service.listCleanupRuns(2, 100);

        assertEquals(1, report.size());
        assertEquals(7L, report.getFirst().id());
        assertEquals(4, report.getFirst().candidateCount());
        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(cleanupRunRepository).findByOrderByStartedAtDescIdDesc(page.capture());
        assertEquals(2, page.getValue().getPageNumber());
        assertEquals(100, page.getValue().getPageSize());
    }

    @Test
    void cleanupItemReportRequiresExistingRunAndReturnsRedactedAuditOnly() {
        FileCleanupItemAudit item = new FileCleanupItemAudit();
        item.setId(8L);
        item.setRunId(7L);
        item.setStoredFileId(42L);
        item.setFileStatus("SAFE");
        item.setExpiryReason("TEMPORARY_IMPORT");
        item.setReferenceState("NONE");
        item.setAction("DRY_RUN");
        item.setRedactedSummary("purpose=IMPORT_DOCUMENT;sizeBucket=lt1MiB");
        item.setCreatedAt(LocalDateTime.of(2026, 8, 26, 10, 0));
        when(cleanupRunRepository.existsById(7L)).thenReturn(true);
        when(cleanupItemAuditRepository.findByRunIdOrderByIdAsc(eq(7L), any())).thenReturn(List.of(item));

        var report = service.listCleanupItems(7L, 0, 1);

        assertEquals(1, report.size());
        assertEquals(42L, report.getFirst().storedFileId());
        assertEquals("purpose=IMPORT_DOCUMENT;sizeBucket=lt1MiB", report.getFirst().redactedSummary());
    }

    @Test
    void unknownCleanupRunIsNotSilentlyRenderedAsAnEmptyReport() {
        when(cleanupRunRepository.existsById(99L)).thenReturn(false);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.listCleanupItems(99L, 0, 20));

        assertEquals(ErrorCode.NOT_FOUND, error.getErrorCode());
    }

    @Test
    void reportRejectsInvalidPageLimitAndRunIdBeforeRepositoryQueries() {
        assertEquals(ErrorCode.PARAM_ERROR, assertThrows(BusinessException.class,
                () -> service.listCleanupRuns(-1, 20)).getErrorCode());
        assertEquals(ErrorCode.PARAM_ERROR, assertThrows(BusinessException.class,
                () -> service.listCleanupRuns(0, 0)).getErrorCode());
        assertEquals(ErrorCode.PARAM_ERROR, assertThrows(BusinessException.class,
                () -> service.listCleanupRuns(1_001, 20)).getErrorCode());
        assertEquals(ErrorCode.PARAM_ERROR, assertThrows(BusinessException.class,
                () -> service.listCleanupItems(null, 0, 20)).getErrorCode());
    }
}
