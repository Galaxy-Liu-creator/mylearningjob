package com.example.learning.file.service;

import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.security.AuthUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileAccessAuthorizerTest {

    @Mock
    private DocumentImportTaskRepository taskRepository;

    @Test
    void allowsOwnerReviewerAndAdminButRejectsOtherUsers() {
        FileAccessAuthorizer authorizer = new FileAccessAuthorizer(taskRepository);
        StoredFile file = new StoredFile();
        file.setId(55L);
        file.setOwnerUserId(10L);
        DocumentImportTask task = new DocumentImportTask();
        task.setOwnerUserId(10L);
        when(taskRepository.findFirstByStoredFileId(55L)).thenReturn(Optional.of(task));

        assertTrue(authorizer.canRead(file, actor(10L, "ROLE_USER")));
        assertTrue(authorizer.canRead(file, actor(20L, "ROLE_REVIEWER")));
        assertTrue(authorizer.canRead(file, actor(30L, "ROLE_ADMIN")));
        assertFalse(authorizer.canRead(file, actor(40L, "ROLE_USER")));
    }

    @Test
    void rejectsUnknownBusinessReferenceForNonOwner() {
        FileAccessAuthorizer authorizer = new FileAccessAuthorizer(taskRepository);
        StoredFile file = new StoredFile();
        file.setId(56L);
        file.setOwnerUserId(10L);
        when(taskRepository.findFirstByStoredFileId(56L)).thenReturn(Optional.empty());

        assertFalse(authorizer.canRead(file, actor(40L, "ROLE_USER")));
        assertFalse(authorizer.canRead(file, null));
    }

    private AuthUser actor(Long id, String role) {
        return new AuthUser(id, "user" + id, role, "jti", null);
    }
}
