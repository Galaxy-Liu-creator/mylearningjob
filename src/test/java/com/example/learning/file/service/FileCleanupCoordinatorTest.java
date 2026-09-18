package com.example.learning.file.service;

import com.example.learning.file.entity.FileCleanupRun;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileCleanupCoordinatorTest {
    @Mock private StoredFileRepository repository;
    @Mock private FileCleanupLeaseManager leaseManager;
    @Mock private FileCleanupItemProcessor itemProcessor;
    @Mock private FileCleanupAuditService auditService;
    @Mock private FileCleanupRunService runService;

    private SimpleMeterRegistry meterRegistry;
    private FileCleanupCoordinator coordinator;
    private String leaseOwner;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        coordinator = new FileCleanupCoordinator(repository, leaseManager, itemProcessor, auditService,
                runService, meterRegistry, true, 2, 60, "instance-a");
        leaseOwner = coordinator.leaseOwner();
    }

    @Test
    void anotherInstanceHoldingTheLeasePreventsASecondRun() {
        when(leaseManager.tryAcquire(leaseOwner, Duration.ofSeconds(60))).thenReturn(false);

        coordinator.cleanupExpired();

        verify(runService, never()).start(any(Boolean.class), any());
        assertEquals(1.0, meterRegistry.get("security.file_cleanup.lease")
                .tag("outcome", "contended").counter().count());
    }

    @Test
    void configuredInstanceIdIsOnlyAPrefixAndCannotCollideAcrossProcesses() {
        FileCleanupCoordinator second = new FileCleanupCoordinator(repository, leaseManager, itemProcessor,
                auditService, runService, meterRegistry, true, 2, 60, "instance-a");

        assertTrue(leaseOwner.startsWith("instance-a-"));
        assertTrue(second.leaseOwner().startsWith("instance-a-"));
        assertNotEquals(leaseOwner, second.leaseOwner());
    }

    @Test
    void itemFailureCompletesTheRunWithVisibleFailuresAndReleasesLease() {
        StoredFile candidate = candidate();
        when(leaseManager.tryAcquire(leaseOwner, Duration.ofSeconds(60))).thenReturn(true);
        when(leaseManager.renew(leaseOwner, Duration.ofSeconds(60))).thenReturn(true);
        when(leaseManager.isActive(leaseOwner)).thenReturn(true);
        when(leaseManager.release(leaseOwner)).thenReturn(true);
        when(runService.start(true, leaseOwner)).thenReturn(9L);
        when(repository.findNextExpired(any(), any(), any(), anyLong(), any(Pageable.class)))
                .thenReturn(List.of(candidate));
        when(itemProcessor.process(eq(9L), eq(11L), any(LocalDateTime.class), eq(true)))
                .thenThrow(new IllegalStateException("database failure"));

        coordinator.cleanupExpired();

        ArgumentCaptor<FileCleanupRun.RunStatus> status = ArgumentCaptor.forClass(FileCleanupRun.RunStatus.class);
        ArgumentCaptor<FileCleanupRunService.CleanupStats> stats =
                ArgumentCaptor.forClass(FileCleanupRunService.CleanupStats.class);
        verify(runService).finish(eq(9L), status.capture(), stats.capture());
        assertEquals(FileCleanupRun.RunStatus.COMPLETED_WITH_FAILURES, status.getValue());
        assertEquals(1, stats.getValue().failed());
        verify(auditService).record(9L, candidate, "NOT_EVALUATED", "FAILED", "IllegalStateException");
        verify(leaseManager).release(leaseOwner);
    }

    @Test
    void losingTheLeaseStopsBeforeReadingCandidatesAndMarksRunFailed() {
        when(leaseManager.tryAcquire(leaseOwner, Duration.ofSeconds(60))).thenReturn(true);
        when(leaseManager.renew(leaseOwner, Duration.ofSeconds(60))).thenReturn(false);
        when(leaseManager.release(leaseOwner)).thenReturn(false);
        when(runService.start(true, leaseOwner)).thenReturn(9L);

        coordinator.cleanupExpired();

        verify(repository, never()).findNextExpired(any(), any(), any(), anyLong(), any(Pageable.class));
        verify(runService).finish(eq(9L), eq(FileCleanupRun.RunStatus.FAILED), any());
        assertEquals(1.0, meterRegistry.get("security.file_cleanup.lease")
                .tag("outcome", "renew_failed").counter().count());
    }

    private StoredFile candidate() {
        StoredFile file = new StoredFile();
        file.setId(11L);
        file.setSizeBytes(4096L);
        file.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        file.setStatus(StoredFile.Status.SAFE);
        file.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        return file;
    }
}
