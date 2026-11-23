package com.example.learning.resource.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.resource.dto.RecordResourceReadRequest;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.AuthUser;
import com.example.learning.study.mapper.ResourceReadingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResourceReadingServiceTest {

    @Mock
    private LearningResourceRepository resourceRepository;
    @Mock
    private LearningResourceBlockRepository blockRepository;
    @Mock
    private ResourceReadingMapper resourceReadingMapper;

    private ResourceReadingService service;

    @BeforeEach
    void setUp() {
        service = new ResourceReadingService(resourceRepository, blockRepository, resourceReadingMapper);
    }

    @Test
    void recordReading_publishedResource_clampsBlockSortAndPersistsBookmark() {
        LearningResource resource = new LearningResource();
        resource.setId(12L);
        resource.setSubjectId(5L);
        resource.setStatus(ResourceStatus.PUBLISHED);
        when(resourceRepository.findById(12L)).thenReturn(Optional.of(resource));
        when(blockRepository.countByResourceId(12L)).thenReturn(25L);

        AuthUser actor = new AuthUser(7L, "alice", "ROLE_USER", null, null);
        service.recordReading(12L, new RecordResourceReadRequest(45, 99, true, 0.96, true, false), actor);

        verify(resourceReadingMapper).upsertDailyRead(
                eq(7L), eq(12L), eq(5L), eq(LocalDate.now()),
                eq(45), eq(25), eq(25), eq(0.96), eq(true), eq(false), eq(25), eq(1));
    }

    @Test
    void recordReading_preserveBookmark_carriesOverPreviousUnfinishedPosition() {
        LearningResource resource = new LearningResource();
        resource.setId(12L);
        resource.setSubjectId(5L);
        resource.setStatus(ResourceStatus.PUBLISHED);
        when(resourceRepository.findById(12L)).thenReturn(Optional.of(resource));
        when(blockRepository.countByResourceId(12L)).thenReturn(25L);
        when(resourceReadingMapper.selectLatestBookmark(7L, 12L))
                .thenReturn(new ResourceVO.ReadingBookmarkVO(8, 25, 0.34, false, LocalDateTime.now().minusDays(1)));

        AuthUser actor = new AuthUser(7L, "alice", "ROLE_USER", null, null);
        service.recordReading(12L, new RecordResourceReadRequest(0, 1, true, 0.0, false, true), actor);

        verify(resourceReadingMapper).upsertDailyRead(
                eq(7L), eq(12L), eq(5L), eq(LocalDate.now()),
                eq(0), eq(1), eq(8), eq(0.34), eq(false), eq(true), eq(25), eq(1));
    }

    @Test
    void recordReading_draftOrMissingResource_rejectedWithNotFound() {
        LearningResource draft = new LearningResource();
        draft.setId(13L);
        draft.setStatus(ResourceStatus.PENDING);
        when(resourceRepository.findById(13L)).thenReturn(Optional.of(draft));

        AuthUser actor = new AuthUser(7L, "alice", "ROLE_USER", null, null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.recordReading(13L, new RecordResourceReadRequest(10, 1, true), actor));
        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, ex.getErrorCode());
        verifyNoInteractions(resourceReadingMapper);
    }

    @Test
    void recordReading_outOfRangeDeltaSeconds_rejected() {
        LearningResource resource = new LearningResource();
        resource.setId(12L);
        resource.setSubjectId(5L);
        resource.setStatus(ResourceStatus.PUBLISHED);
        when(resourceRepository.findById(12L)).thenReturn(Optional.of(resource));

        AuthUser actor = new AuthUser(7L, "alice", "ROLE_USER", null, null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.recordReading(12L, new RecordResourceReadRequest(301, 1, false), actor));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        verifyNoInteractions(resourceReadingMapper);
    }
}
