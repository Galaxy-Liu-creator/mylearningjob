package com.example.learning.resource.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.AuthUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 学习资源编辑（标题/摘要）单元测试。
 */
@ExtendWith(MockitoExtension.class)
class LearningResourceServiceUpdateTest {

    private static final Long RESOURCE_ID = 1L;
    private static final Long TASK_ID = 2L;
    private static final AuthUser OWNER = new AuthUser(10L, "owner", "ROLE_STUDENT", "jti", null);

    @Mock
    private LearningResourceRepository resourceRepository;

    @Mock
    private LearningResourceBlockRepository blockRepository;

    @Mock
    private DocumentImportTaskRepository taskRepository;

    @Mock
    private StoredFileService storedFileService;

    private LearningResourceService service;

    @BeforeEach
    void setUp() {
        service = new LearningResourceService(resourceRepository, blockRepository, taskRepository, new ObjectMapper(),
                storedFileService);
    }

    private LearningResource resource() {
        LearningResource resource = new LearningResource();
        resource.setId(RESOURCE_ID);
        resource.setTaskId(TASK_ID);
        resource.setStatus(ResourceStatus.PENDING);
        resource.setTitle("旧标题");
        resource.setSummary("旧摘要");
        DocumentImportTask task = new DocumentImportTask();
        task.setOwnerUserId(OWNER.id());
        when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));
        when(resourceRepository.findById(RESOURCE_ID)).thenReturn(Optional.of(resource));
        return resource;
    }

    @Test
    void update_trimsAndSaves() {
        LearningResource resource = resource();
        when(resourceRepository.save(resource)).thenReturn(resource);
        when(blockRepository.findByResourceIdOrderBySort(RESOURCE_ID)).thenReturn(List.of());

        ResourceVO vo = service.updateResource(RESOURCE_ID, "  新标题  ", "  新摘要  ", OWNER);

        assertEquals("新标题", resource.getTitle());
        assertEquals("新摘要", resource.getSummary());
        assertEquals("新标题", vo.title());
        verify(resourceRepository).save(resource);
    }

    @Test
    void update_blankSummary_clearedToNull() {
        LearningResource resource = resource();
        when(resourceRepository.save(resource)).thenReturn(resource);
        when(blockRepository.findByResourceIdOrderBySort(RESOURCE_ID)).thenReturn(List.of());

        service.updateResource(RESOURCE_ID, "新标题", "   ", OWNER);

        assertNull(resource.getSummary());
    }

    @Test
    void update_blankTitle_throws() {
        resource();

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateResource(RESOURCE_ID, "  ", "摘要", OWNER));

        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        verify(resourceRepository, never()).save(any());
    }

    @Test
    void update_notFound_throws() {
        when(resourceRepository.findById(RESOURCE_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateResource(RESOURCE_ID, "标题", null, OWNER));

        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void update_publishedResource_ownerIsForbidden() {
        LearningResource resource = resource();
        resource.setStatus(ResourceStatus.PUBLISHED);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateResource(RESOURCE_ID, "新标题", null, OWNER));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(resourceRepository, never()).save(any());
    }

    @Test
    void update_publishedResource_reviewerIsAllowed() {
        LearningResource resource = resource();
        resource.setStatus(ResourceStatus.PUBLISHED);
        when(resourceRepository.save(resource)).thenReturn(resource);
        when(blockRepository.findByResourceIdOrderBySort(RESOURCE_ID)).thenReturn(List.of());
        AuthUser reviewer = new AuthUser(11L, "reviewer", "ROLE_REVIEWER", "jti", null);

        ResourceVO result = service.updateResource(RESOURCE_ID, "审核后标题", null, reviewer);

        assertEquals("审核后标题", result.title());
        assertTrue(result.canEdit());
    }

    @Test
    void detail_unpublishedResource_isHiddenFromOtherUsers() {
        resource();
        AuthUser stranger = new AuthUser(99L, "stranger", "ROLE_USER", "jti", null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getResourceDetail(RESOURCE_ID, stranger));

        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, ex.getErrorCode());
        verify(blockRepository, never()).findByResourceIdOrderBySort(any());
    }

    @Test
    void detail_publishedResource_isReadableButSourceStaysPrivateForOrdinaryUser() {
        LearningResource resource = resource();
        resource.setStatus(ResourceStatus.PUBLISHED);
        resource.setStoredFileId(88L);
        when(blockRepository.findByResourceIdOrderBySort(RESOURCE_ID)).thenReturn(List.of());
        AuthUser ordinary = new AuthUser(99L, "ordinary", "ROLE_USER", "jti", null);

        ResourceVO result = service.getResourceDetail(RESOURCE_ID, ordinary);

        assertFalse(result.canEdit());
        assertFalse(result.canDownloadSource());
        assertNull(result.sourceStoredFileId());
    }

    @Test
    void detail_publishedResource_stillRequiresAuthenticatedActorAtServiceBoundary() {
        LearningResource resource = resource();
        resource.setStatus(ResourceStatus.PUBLISHED);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getResourceDetail(RESOURCE_ID, null));

        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void delete_rechecksAdminRoleInService() {
        AuthUser ordinary = new AuthUser(99L, "ordinary", "ROLE_USER", "jti", null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteResource(RESOURCE_ID, ordinary));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(resourceRepository, never()).deleteById(any());
    }

    @Test
    void delete_adminMayRemoveResource() {
        AuthUser admin = new AuthUser(1L, "admin", "ROLE_ADMIN", "jti", null);

        service.deleteResource(RESOURCE_ID, admin);

        verify(blockRepository).deleteByResourceId(RESOURCE_ID);
        verify(resourceRepository).deleteById(RESOURCE_ID);
    }

    @Test
    void delete_adminCleansUpOrphanChunksWhenLastResourceOfTaskIsDeleted() {
        DocumentChunkRepository chunkRepository = mock(DocumentChunkRepository.class);
        LearningResourceService fullService = new LearningResourceService(
                resourceRepository, blockRepository, taskRepository, new ObjectMapper(),
                storedFileService, null, null, null, chunkRepository);
        LearningResource resource = new LearningResource();
        resource.setId(RESOURCE_ID);
        resource.setTaskId(TASK_ID);
        when(resourceRepository.findById(RESOURCE_ID)).thenReturn(Optional.of(resource));
        when(resourceRepository.existsByTaskId(TASK_ID)).thenReturn(false);

        fullService.deleteResource(RESOURCE_ID, new AuthUser(1L, "admin", "ROLE_ADMIN", "jti", null));

        verify(blockRepository).deleteByResourceId(RESOURCE_ID);
        verify(resourceRepository).deleteById(RESOURCE_ID);
        verify(chunkRepository).deleteByTaskId(TASK_ID);
    }

    @Test
    void delete_adminKeepsChunksWhenAnotherResourceStillReferencesTask() {
        DocumentChunkRepository chunkRepository = mock(DocumentChunkRepository.class);
        LearningResourceService fullService = new LearningResourceService(
                resourceRepository, blockRepository, taskRepository, new ObjectMapper(),
                storedFileService, null, null, null, chunkRepository);
        LearningResource resource = new LearningResource();
        resource.setId(RESOURCE_ID);
        resource.setTaskId(TASK_ID);
        when(resourceRepository.findById(RESOURCE_ID)).thenReturn(Optional.of(resource));
        when(resourceRepository.existsByTaskId(TASK_ID)).thenReturn(true);

        fullService.deleteResource(RESOURCE_ID, new AuthUser(1L, "admin", "ROLE_ADMIN", "jti", null));

        verify(chunkRepository, never()).deleteByTaskId(any());
    }
}
