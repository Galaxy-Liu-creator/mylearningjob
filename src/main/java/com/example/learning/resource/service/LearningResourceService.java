package com.example.learning.resource.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.resource.dto.ResourceBlockVO;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.LearningResourceBlock;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 学习资源服务
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LearningResourceService {

    private final LearningResourceRepository resourceRepository;
    private final LearningResourceBlockRepository blockRepository;
    private final ObjectMapper objectMapper;

    /**
     * 从导入任务发布学习资源
     */
    @Transactional
    public LearningResource publishFromImportTask(DocumentImportTask task) {
        if (task.getAiResult() == null) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "任务尚未完成AI抽取");
        }

        try {
            LearningResourceExtractionResult extractionResult = objectMapper.readValue(
                    task.getAiResult(), LearningResourceExtractionResult.class);

            // 创建学习资源
            LearningResource resource = new LearningResource();
            resource.setSubjectId(task.getSubjectId());
            resource.setCategoryId(task.getCategoryId());
            resource.setTaskId(task.getId());
            resource.setTitle(extractionResult.getTitle());
            resource.setFileUrl(task.getFileUrl());
            resource.setStatus(ResourceStatus.PUBLISHED);

            resource = resourceRepository.save(resource);

            // 创建知识板块
            int sort = 0;
            for (LearningResourceExtractionResult.Block blockData : extractionResult.getBlocks()) {
                LearningResourceBlock block = new LearningResourceBlock();
                block.setResourceId(resource.getId());
                block.setTitle(blockData.getTitle());
                block.setSummary(blockData.getSummary());
                block.setKeyPointsJson(objectMapper.writeValueAsString(blockData.getKeyPoints()));
                block.setExamplesJson(objectMapper.writeValueAsString(blockData.getExamples()));
                block.setSort(sort++);
                block.setPageRange(blockData.getPageRange());
                blockRepository.save(block);
            }

            log.info("学习资源发布成功, resourceId={}, blocks={}", resource.getId(), sort);
            return resource;

        } catch (JsonProcessingException e) {
            log.error("解析AI抽取结果失败", e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "解析AI抽取结果失败");
        }
    }

    /**
     * 查询资源详情（包含所有板块）
     */
    public ResourceVO getResourceDetail(Long resourceId) {
        LearningResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        List<LearningResourceBlock> blocks = blockRepository.findByResourceIdOrderBySort(resourceId);

        return toVO(resource, blocks);
    }

    /**
     * 根据学科查询资源列表
     */
    public List<ResourceVO> getResourcesBySubject(Long subjectId) {
        List<LearningResource> resources = resourceRepository
                .findBySubjectIdAndStatusOrderByCreatedAtDesc(subjectId, ResourceStatus.PUBLISHED);

        return resources.stream()
                .map(r -> toVO(r, blockRepository.findByResourceIdOrderBySort(r.getId())))
                .toList();
    }

    /**
     * 根据分类查询资源列表
     */
    public List<ResourceVO> getResourcesByCategory(Long categoryId) {
        List<LearningResource> resources = resourceRepository
                .findByCategoryIdAndStatusOrderByCreatedAtDesc(categoryId, ResourceStatus.PUBLISHED);

        return resources.stream()
                .map(r -> toVO(r, blockRepository.findByResourceIdOrderBySort(r.getId())))
                .toList();
    }

    /**
     * 编辑资源基本信息（标题/摘要；知识板块由 AI 生成，不在此处编辑）
     */
    @Transactional
    public ResourceVO updateResource(Long resourceId, String title, String summary) {
        LearningResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        if (title == null || title.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "资源标题不能为空");
        }

        resource.setTitle(title.trim());
        resource.setSummary(summary == null || summary.isBlank() ? null : summary.trim());
        resource = resourceRepository.save(resource);

        return toVO(resource, blockRepository.findByResourceIdOrderBySort(resourceId));
    }

    /**
     * 删除资源
     */
    @Transactional
    public void deleteResource(Long resourceId) {
        blockRepository.deleteByResourceId(resourceId);
        resourceRepository.deleteById(resourceId);
    }

    private ResourceVO toVO(LearningResource resource, List<LearningResourceBlock> blocks) {
        List<ResourceBlockVO> blockVOs = new ArrayList<>();

        for (LearningResourceBlock block : blocks) {
            List<String> keyPoints = parseJsonArray(block.getKeyPointsJson());
            List<String> examples = parseJsonArray(block.getExamplesJson());

            blockVOs.add(new ResourceBlockVO(
                    block.getId(),
                    block.getResourceId(),
                    block.getTitle(),
                    block.getSummary(),
                    keyPoints,
                    examples,
                    block.getSort(),
                    block.getPageRange()
            ));
        }

        return new ResourceVO(
                resource.getId(),
                resource.getSubjectId(),
                resource.getCategoryId(),
                resource.getTitle(),
                resource.getSummary(),
                resource.getFileUrl(),
                resource.getStatus(),
                blockVOs,
                resource.getCreatedAt(),
                resource.getUpdatedAt()
        );
    }

    private List<String> parseJsonArray(String json) {
        if (json == null || json.isEmpty()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (JsonProcessingException e) {
            log.warn("解析JSON数组失败: {}", json, e);
            return List.of();
        }
    }
}
