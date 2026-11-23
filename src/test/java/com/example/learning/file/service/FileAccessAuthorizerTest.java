package com.example.learning.file.service;

import com.example.learning.document.entity.DocumentImportAsset;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.repository.DocumentImportAssetRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceAssetRepository;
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

    @Mock
    private DocumentImportAssetRepository importAssetRepository;

    @Mock
    private LearningResourceAssetRepository resourceAssetRepository;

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

    @Test
    void allowsAuthenticatedLearnerForPublishedResourceImageButRestrictsDraftImportAsset() {
        FileAccessAuthorizer authorizer = new FileAccessAuthorizer(
                taskRepository, importAssetRepository, resourceAssetRepository);

        StoredFile publishedImg = new StoredFile();
        publishedImg.setId(71L);
        publishedImg.setOwnerUserId(10L);
        publishedImg.setPurpose(StoredFile.Purpose.IMAGE);
        when(taskRepository.findFirstByStoredFileId(71L)).thenReturn(Optional.empty());
        when(resourceAssetRepository.existsByStoredFileIdAndResourceStatus(71L, ResourceStatus.PUBLISHED))
                .thenReturn(true);

        assertTrue(authorizer.canRead(publishedImg, actor(40L, "ROLE_USER")));
        assertFalse(authorizer.canRead(publishedImg, null));

        StoredFile draftImg = new StoredFile();
        draftImg.setId(72L);
        draftImg.setOwnerUserId(10L);
        draftImg.setPurpose(StoredFile.Purpose.IMAGE);
        DocumentImportAsset asset = new DocumentImportAsset();
        asset.setTaskId(9L);
        asset.setStoredFileId(72L);
        DocumentImportTask task = new DocumentImportTask();
        task.setId(9L);
        task.setOwnerUserId(10L);
        when(taskRepository.findFirstByStoredFileId(72L)).thenReturn(Optional.empty());
        when(resourceAssetRepository.existsByStoredFileIdAndResourceStatus(72L, ResourceStatus.PUBLISHED))
                .thenReturn(false);
        when(importAssetRepository.findFirstByStoredFileId(72L)).thenReturn(Optional.of(asset));
        when(taskRepository.findById(9L)).thenReturn(Optional.of(task));

        assertTrue(authorizer.canRead(draftImg, actor(10L, "ROLE_USER")));
        assertTrue(authorizer.canRead(draftImg, actor(20L, "ROLE_REVIEWER")));
        assertFalse(authorizer.canRead(draftImg, actor(40L, "ROLE_USER")));
    }

    private AuthUser actor(Long id, String role) {
        return new AuthUser(id, "user" + id, role, "jti", null);
    }
}
