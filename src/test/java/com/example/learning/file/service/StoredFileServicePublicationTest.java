package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.entity.StoredFilePublicationAudit;
import com.example.learning.file.repository.FileCleanupControlAuditRepository;
import com.example.learning.file.repository.FileCleanupControlRepository;
import com.example.learning.file.repository.FileCleanupItemAuditRepository;
import com.example.learning.file.repository.FileCleanupRunRepository;
import com.example.learning.file.repository.StoredFilePublicationAuditRepository;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.security.AuthUser;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StoredFileServicePublicationTest {
    @Mock private StoredFileRepository repository;
    @Mock private StoredFilePublicationAuditRepository publicationAuditRepository;

    private StoredFileService service;
    private StoredFile file;

    @BeforeEach
    void setUp() {
        service = new StoredFileService(repository, org.mockito.Mockito.mock(FileStorage.class),
                org.mockito.Mockito.mock(FileSignatureVerifier.class), org.mockito.Mockito.mock(MalwareScanner.class),
                org.mockito.Mockito.mock(FileAccessAuthorizer.class), publicationAuditRepository,
                org.mockito.Mockito.mock(FileCleanupControlRepository.class),
                org.mockito.Mockito.mock(FileCleanupControlAuditRepository.class),
                org.mockito.Mockito.mock(FileCleanupRunRepository.class),
                org.mockito.Mockito.mock(FileCleanupItemAuditRepository.class), new SimpleMeterRegistry());
        file = new StoredFile();
        file.setId(77L);
        file.setOwnerUserId(3L);
        file.setPurpose(StoredFile.Purpose.IMAGE);
        file.setStatus(StoredFile.Status.SAFE);
        file.setVisibility(StoredFile.Visibility.PRIVATE);
        when(repository.findById(77L)).thenReturn(Optional.of(file));
    }

    @Test
    void publishAndRevokePersistActorBusinessReferenceAndReason() {
        AuthUser actor = actor();

        StoredFileService.PublicationResult published = service.updatePublication(
                77L, true, " SUBJECT_COVER ", 5L, " approved ", actor);

        assertEquals(StoredFile.Visibility.PUBLISHED_PUBLIC, file.getVisibility());
        assertEquals("/api/public/files/77", published.publicUrl());
        ArgumentCaptor<StoredFilePublicationAudit> audit = ArgumentCaptor.forClass(StoredFilePublicationAudit.class);
        verify(publicationAuditRepository).save(audit.capture());
        assertEquals(StoredFilePublicationAudit.Action.PUBLISH, audit.getValue().getAction());
        assertEquals(19L, audit.getValue().getActorUserId());
        assertEquals("SUBJECT_COVER", audit.getValue().getReferenceType());
        assertEquals(5L, audit.getValue().getReferenceId());
        assertEquals("approved", audit.getValue().getReason());

        StoredFileService.PublicationResult revoked = service.updatePublication(
                77L, false, "SUBJECT_COVER", 5L, "replaced", actor);
        assertEquals(StoredFile.Visibility.PRIVATE, file.getVisibility());
        assertNull(revoked.publicUrl());
    }

    @Test
    void repeatedStateAndUnsafeImagesAreRejectedWithoutAudit() {
        BusinessException repeated = assertThrows(BusinessException.class,
                () -> service.updatePublication(77L, false, "SUBJECT_COVER", 5L, "repeat", actor()));
        assertEquals(ErrorCode.INVALID_OPERATION, repeated.getErrorCode());
        verify(publicationAuditRepository, never()).save(org.mockito.ArgumentMatchers.any());

        file.setStatus(StoredFile.Status.REJECTED);
        BusinessException unsafe = assertThrows(BusinessException.class,
                () -> service.updatePublication(77L, true, "SUBJECT_COVER", 5L, "unsafe", actor()));
        assertEquals(ErrorCode.INVALID_OPERATION, unsafe.getErrorCode());
    }

    private AuthUser actor() {
        return new AuthUser(19L, "admin", "ROLE_ADMIN", "jti", Instant.now().plusSeconds(60), "sid");
    }
}
