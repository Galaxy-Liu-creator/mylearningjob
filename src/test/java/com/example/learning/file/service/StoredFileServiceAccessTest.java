package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.FileCleanupControlAuditRepository;
import com.example.learning.file.repository.FileCleanupControlRepository;
import com.example.learning.file.repository.FileCleanupItemAuditRepository;
import com.example.learning.file.repository.FileCleanupRunRepository;
import com.example.learning.file.repository.StoredFilePublicationAuditRepository;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.security.AuthUser;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StoredFileServiceAccessTest {

    private final StoredFileRepository repository = mock(StoredFileRepository.class);
    private final FileStorage storage = mock(FileStorage.class);
    private final FileAccessAuthorizer accessAuthorizer = mock(FileAccessAuthorizer.class);
    private final StoredFileService service = new StoredFileService(
            repository,
            storage,
            mock(FileSignatureVerifier.class),
            mock(MalwareScanner.class),
            accessAuthorizer,

            mock(StoredFilePublicationAuditRepository.class),
            mock(FileCleanupControlRepository.class),
            mock(FileCleanupControlAuditRepository.class),
            mock(FileCleanupRunRepository.class),
            mock(FileCleanupItemAuditRepository.class),
            mock(MeterRegistry.class));

    @Test
    void privateDownloadRejectsUnsafeUnauthenticatedAndUnauthorizedActors() {
        StoredFile file = storedFile();
        file.setStatus(StoredFile.Status.QUARANTINED);
        when(repository.findById(42L)).thenReturn(Optional.of(file));

        assertError(ErrorCode.NOT_FOUND, () -> service.downloadPrivate(42L, user(7L, "ROLE_USER")));

        file.setStatus(StoredFile.Status.SAFE);
        assertError(ErrorCode.UNAUTHORIZED, () -> service.downloadPrivate(42L, null));

        AuthUser stranger = user(8L, "ROLE_USER");
        when(accessAuthorizer.canRead(file, stranger)).thenReturn(false);
        assertError(ErrorCode.FORBIDDEN, () -> service.downloadPrivate(42L, stranger));
    }

    @Test
    void privateDownloadAllowsAnActorOnlyAfterTheAclApproves() {
        StoredFile file = storedFile();
        AuthUser owner = user(7L, "ROLE_USER");
        ByteArrayResource resource = new ByteArrayResource(new byte[]{1, 2, 3});
        when(repository.findById(42L)).thenReturn(Optional.of(file));
        when(accessAuthorizer.canRead(file, owner)).thenReturn(true);
        when(storage.load("imports/42.pdf")).thenReturn(resource);

        StoredFileService.Downloadable result = service.downloadPrivate(42L, owner);

        assertSame(file, result.metadata());
        assertSame(resource, result.resource());
    }

    @Test
    void publicImageDownloadRequiresEveryPublishedSafetyCondition() {
        StoredFile file = storedFile();
        file.setPurpose(StoredFile.Purpose.IMAGE);
        file.setVisibility(StoredFile.Visibility.PUBLISHED_PUBLIC);
        ByteArrayResource resource = new ByteArrayResource(new byte[]{1});
        when(repository.findById(42L)).thenReturn(Optional.of(file));
        when(storage.load("imports/42.pdf")).thenReturn(resource);

        assertSame(resource, service.downloadPublicImage(42L).resource());

        file.setStatus(StoredFile.Status.REJECTED);
        assertError(ErrorCode.NOT_FOUND, () -> service.downloadPublicImage(42L));

        file.setStatus(StoredFile.Status.SAFE);
        file.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        assertError(ErrorCode.NOT_FOUND, () -> service.downloadPublicImage(42L));

        file.setPurpose(StoredFile.Purpose.IMAGE);
        file.setVisibility(StoredFile.Visibility.PRIVATE);
        assertError(ErrorCode.NOT_FOUND, () -> service.downloadPublicImage(42L));
    }

    @Test
    void businessReferenceUsesTheCleanupRowLockAndRetainsTheFile() {
        StoredFile file = storedFile();
        file.setExpiresAt(LocalDateTime.now().plusHours(1));
        file.setExpiryReason(StoredFile.ExpiryReason.TEMPORARY_IMPORT);
        when(repository.findByIdForUpdate(42L)).thenReturn(Optional.of(file));
        when(repository.save(file)).thenReturn(file);

        StoredFile result = service.requireSafeAndRetainForReference(
                42L, 7L, StoredFile.Purpose.IMPORT_DOCUMENT, false);

        assertSame(file, result);
        assertEquals(null, file.getExpiresAt());
        assertEquals(null, file.getExpiryReason());
        verify(repository).findByIdForUpdate(42L);
        verify(repository).save(file);
    }

    @Test
    void explicitRetainAlsoUsesTheCleanupRowLock() {
        StoredFile file = storedFile();
        file.setExpiresAt(LocalDateTime.now().plusHours(1));
        file.setExpiryReason(StoredFile.ExpiryReason.TEMPORARY_IMPORT);
        when(repository.findByIdForUpdate(42L)).thenReturn(Optional.of(file));

        service.retain(42L, 7L);

        assertEquals(null, file.getExpiresAt());
        assertEquals(null, file.getExpiryReason());
        verify(repository).findByIdForUpdate(42L);
        verify(repository).save(file);
    }

    private StoredFile storedFile() {
        StoredFile file = new StoredFile();
        file.setId(42L);
        file.setOwnerUserId(7L);
        file.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        file.setStorageKey("imports/42.pdf");
        file.setStatus(StoredFile.Status.SAFE);
        file.setVisibility(StoredFile.Visibility.PRIVATE);
        return file;
    }

    private AuthUser user(long id, String role) {
        return new AuthUser(id, "user-" + id, role, "jti-" + id, Instant.now().plusSeconds(60), "sid-" + id);
    }

    private void assertError(ErrorCode expected, Runnable action) {
        assertEquals(expected, assertThrows(BusinessException.class, action::run).getErrorCode());
    }
}
