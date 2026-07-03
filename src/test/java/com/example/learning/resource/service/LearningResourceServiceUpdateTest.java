package com.example.learning.resource.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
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

    @Mock
    private LearningResourceRepository resourceRepository;

    @Mock
    private LearningResourceBlockRepository blockRepository;

    private LearningResourceService service;

    @BeforeEach
    void setUp() {
        service = new LearningResourceService(resourceRepository, blockRepository, new ObjectMapper());
    }

    private LearningResource resource() {
        LearningResource resource = new LearningResource();
        resource.setId(RESOURCE_ID);
        resource.setTitle("旧标题");
        resource.setSummary("旧摘要");
        when(resourceRepository.findById(RESOURCE_ID)).thenReturn(Optional.of(resource));
        return resource;
    }

    @Test
    void update_trimsAndSaves() {
        LearningResource resource = resource();
        when(resourceRepository.save(resource)).thenReturn(resource);
        when(blockRepository.findByResourceIdOrderBySort(RESOURCE_ID)).thenReturn(List.of());

        ResourceVO vo = service.updateResource(RESOURCE_ID, "  新标题  ", "  新摘要  ");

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

        service.updateResource(RESOURCE_ID, "新标题", "   ");

        assertNull(resource.getSummary());
    }

    @Test
    void update_blankTitle_throws() {
        resource();

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateResource(RESOURCE_ID, "  ", "摘要"));

        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        verify(resourceRepository, never()).save(any());
    }

    @Test
    void update_notFound_throws() {
        when(resourceRepository.findById(RESOURCE_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateResource(RESOURCE_ID, "标题", null));

        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, ex.getErrorCode());
    }
}
