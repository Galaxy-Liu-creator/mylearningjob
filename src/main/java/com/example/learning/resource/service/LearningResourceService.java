package com.example.learning.resource.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.util.ChapterOrderComparator;
import com.example.learning.document.entity.DocumentImportAsset;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportAssetRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.resource.dto.ResourceBlockVO;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.LearningResourceAsset;
import com.example.learning.resource.entity.LearningResourceBlock;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceAssetRepository;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.AuthUser;
import com.example.learning.study.mapper.ResourceReadingMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 学习资源服务
 */
@Service
@Slf4j
public class LearningResourceService {

    private final LearningResourceRepository resourceRepository;
    private final LearningResourceBlockRepository blockRepository;
    private final DocumentImportTaskRepository taskRepository;
    private final ObjectMapper objectMapper;
    private final StoredFileService storedFileService;
    private final DocumentImportAssetRepository importAssetRepository;
    private final LearningResourceAssetRepository resourceAssetRepository;
    private final ResourceReadingMapper resourceReadingMapper;
    private final DocumentChunkRepository chunkRepository;

    public LearningResourceService(LearningResourceRepository resourceRepository,
                                   LearningResourceBlockRepository blockRepository,
                                   DocumentImportTaskRepository taskRepository,
                                   ObjectMapper objectMapper,
                                   StoredFileService storedFileService,
                                   DocumentImportAssetRepository importAssetRepository,
                                   LearningResourceAssetRepository resourceAssetRepository) {
        this(resourceRepository, blockRepository, taskRepository, objectMapper, storedFileService,
                importAssetRepository, resourceAssetRepository, null, null);
    }

    public LearningResourceService(LearningResourceRepository resourceRepository,
                                   LearningResourceBlockRepository blockRepository,
                                   DocumentImportTaskRepository taskRepository,
                                   ObjectMapper objectMapper,
                                   StoredFileService storedFileService,
                                   DocumentImportAssetRepository importAssetRepository,
                                   LearningResourceAssetRepository resourceAssetRepository,
                                   ResourceReadingMapper resourceReadingMapper) {
        this(resourceRepository, blockRepository, taskRepository, objectMapper, storedFileService,
                importAssetRepository, resourceAssetRepository, resourceReadingMapper, null);
    }

    @Autowired
    public LearningResourceService(LearningResourceRepository resourceRepository,
                                   LearningResourceBlockRepository blockRepository,
                                   DocumentImportTaskRepository taskRepository,
                                   ObjectMapper objectMapper,
                                   StoredFileService storedFileService,
                                   DocumentImportAssetRepository importAssetRepository,
                                   LearningResourceAssetRepository resourceAssetRepository,
                                   ResourceReadingMapper resourceReadingMapper,
                                   DocumentChunkRepository chunkRepository) {
        this.resourceRepository = resourceRepository;
        this.blockRepository = blockRepository;
        this.taskRepository = taskRepository;
        this.objectMapper = objectMapper;
        this.storedFileService = storedFileService;
        this.importAssetRepository = importAssetRepository;
        this.resourceAssetRepository = resourceAssetRepository;
        this.resourceReadingMapper = resourceReadingMapper;
        this.chunkRepository = chunkRepository;
    }

    /** 兼容历史 5 参构造（既有单元测试）。 */
    public LearningResourceService(LearningResourceRepository resourceRepository,
                                   LearningResourceBlockRepository blockRepository,
                                   DocumentImportTaskRepository taskRepository,
                                   ObjectMapper objectMapper,
                                   StoredFileService storedFileService) {
        this(resourceRepository, blockRepository, taskRepository, objectMapper, storedFileService, null, null);
    }

    /**
     * 从导入任务发布学习资源
     */
    @Transactional
    public LearningResource publishFromImportTask(DocumentImportTask task) {
        if (task.getAiResult() == null) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "任务尚未完成AI抽取");
        }
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "历史导入任务已冻结，不能发布");
        }
        storedFileService.lockForBusinessReference(task.getStoredFileId());

        try {
            LearningResourceExtractionResult extractionResult = objectMapper.readValue(
                    task.getAiResult(), LearningResourceExtractionResult.class);

            Map<Long, DocumentImportAsset> allowedAssets = new LinkedHashMap<>();
            if (importAssetRepository != null) {
                for (DocumentImportAsset asset : importAssetRepository.findByTaskIdOrderByIdAsc(task.getId())) {
                    allowedAssets.put(asset.getStoredFileId(), asset);
                }
            }

            // 创建学习资源
            LearningResource resource = new LearningResource();
            resource.setSubjectId(task.getSubjectId());
            resource.setCategoryId(task.getCategoryId());
            resource.setTaskId(task.getId());
            resource.setTitle(extractionResult.getTitle());
            resource.setStoredFileId(task.getStoredFileId());
            // 新资源不再复制历史上传路径；原始文件通过受保护的 stored file 下载接口访问。
            resource.setFileUrl(null);
            resource.setStatus(ResourceStatus.PUBLISHED);

            resource = resourceRepository.save(resource);

            Set<Long> referencedAssetFileIds = new LinkedHashSet<>();

            // 创建知识板块
            int sort = 0;
            List<LearningResourceExtractionResult.Block> rawBlocks = extractionResult.getBlocks() != null
                    ? extractionResult.getBlocks()
                    : List.of();
            for (LearningResourceExtractionResult.Block blockData : rawBlocks) {
                LearningResourceBlock block = new LearningResourceBlock();
                block.setResourceId(resource.getId());
                block.setTitle(blockData.getTitle());
                block.setSummary(blankToNull(blockData.getSummary()));
                block.setContentMarkdown(blankToNull(blockData.getContentMarkdown()));
                block.setKeyPointsJson(objectMapper.writeValueAsString(
                        blockData.getKeyPoints() != null ? blockData.getKeyPoints() : List.of()));
                block.setExamplesJson(objectMapper.writeValueAsString(
                        blockData.getExamples() != null ? blockData.getExamples() : List.of()));

                List<LearningResourceExtractionResult.WorkedExample> workedExamples = sanitizeWorkedExamples(
                        blockData.getWorkedExamples());
                block.setWorkedExamplesJson(workedExamples.isEmpty()
                        ? null
                        : objectMapper.writeValueAsString(workedExamples));

                List<LearningResourceExtractionResult.BlockImage> validatedImages = validateAndNormalizeImages(
                        blockData.getImages(), allowedAssets, referencedAssetFileIds);
                block.setImagesJson(validatedImages.isEmpty()
                        ? null
                        : objectMapper.writeValueAsString(validatedImages));

                block.setSort(sort++);
                block.setPageRange(blankToNull(blockData.getPageRange()));
                blockRepository.save(block);
            }

            // 为已发布资源引用的每张受控配图加行锁去过期并落业务引用表（防清理器误删 + 发布态鉴权）
            for (Long assetFileId : referencedAssetFileIds) {
                storedFileService.lockForBusinessReference(assetFileId);
                if (resourceAssetRepository != null) {
                    LearningResourceAsset link = new LearningResourceAsset();
                    link.setResourceId(resource.getId());
                    link.setStoredFileId(assetFileId);
                    resourceAssetRepository.save(link);
                }
            }

            log.info("学习资源发布成功, resourceId={}, blocks={}, images={}",
                    resource.getId(), sort, referencedAssetFileIds.size());
            return resource;

        } catch (JsonProcessingException e) {
            log.error("解析AI抽取结果失败", e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "解析AI抽取结果失败");
        }
    }

    /**
     * 查询资源详情（包含所有板块）
     */
    public ResourceVO getResourceDetail(Long resourceId, AuthUser actor) {
        LearningResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        java.util.Optional<DocumentImportTask> task = taskFor(resource);
        if (!canRead(resource, actor, task)) {
            // 对不可见的草稿资源使用 404，避免跨用户枚举资源存在性。
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        List<LearningResourceBlock> blocks = blockRepository.findByResourceIdOrderBySort(resourceId);
        ResourceVO.ReadingBookmarkVO bookmark = (actor != null && actor.id() != null
                && resource.getStatus() == ResourceStatus.PUBLISHED
                && resourceReadingMapper != null)
                ? resourceReadingMapper.selectLatestBookmark(actor.id(), resourceId)
                : null;

        return toVO(resource, blocks, actor, task, bookmark);
    }

    /**
     * 根据学科查询资源列表（按章节号从小到大排序，无章节号资源按自然序排在后面）
     */
    public List<ResourceVO> getResourcesBySubject(Long subjectId, AuthUser actor) {
        List<LearningResource> resources = resourceRepository
                .findBySubjectIdAndStatusOrderByCreatedAtDesc(subjectId, ResourceStatus.PUBLISHED);

        return resources.stream()
                .sorted(ChapterOrderComparator.comparing(
                        LearningResource::getTitle,
                        LearningResource::getCreatedAt,
                        LearningResource::getId))
                .map(r -> toVO(r, blockRepository.findByResourceIdOrderBySort(r.getId()), actor))
                .toList();
    }

    /**
     * 根据分类查询资源列表（按章节号从小到大排序，无章节号资源按自然序排在后面）
     */
    public List<ResourceVO> getResourcesByCategory(Long categoryId, AuthUser actor) {
        List<LearningResource> resources = resourceRepository
                .findByCategoryIdAndStatusOrderByCreatedAtDesc(categoryId, ResourceStatus.PUBLISHED);

        return resources.stream()
                .sorted(ChapterOrderComparator.comparing(
                        LearningResource::getTitle,
                        LearningResource::getCreatedAt,
                        LearningResource::getId))
                .map(r -> toVO(r, blockRepository.findByResourceIdOrderBySort(r.getId()), actor))
                .toList();
    }

    /**
     * 编辑资源基本信息（标题/摘要；知识板块由 AI 生成，不在此处编辑）
     */
    @Transactional
    public ResourceVO updateResource(Long resourceId, String title, String summary, AuthUser actor) {
        LearningResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        if (!canEdit(resource, actor, taskFor(resource))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "当前账号不能编辑该资源");
        }

        if (title == null || title.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "资源标题不能为空");
        }

        resource.setTitle(title.trim());
        resource.setSummary(summary == null || summary.isBlank() ? null : summary.trim());
        resource = resourceRepository.save(resource);

        return toVO(resource, blockRepository.findByResourceIdOrderBySort(resourceId), actor);
    }

    /**
     * 删除资源
     */
    @Transactional
    public void deleteResource(Long resourceId, AuthUser actor) {
        if (actor == null || !"ROLE_ADMIN".equals(actor.role())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅管理员可以删除资源");
        }
        Long taskId = resourceRepository.findById(resourceId)
                .map(LearningResource::getTaskId)
                .orElse(null);
        if (resourceAssetRepository != null) {
            resourceAssetRepository.deleteByResourceId(resourceId);
        }
        blockRepository.deleteByResourceId(resourceId);
        resourceRepository.deleteById(resourceId);
        // 资源已删除且不再有其他资源引用该导入任务时，同步清理其文档切片，避免孤儿切片残留
        if (taskId != null && chunkRepository != null && !resourceRepository.existsByTaskId(taskId)) {
            chunkRepository.deleteByTaskId(taskId);
        }
    }

    private ResourceVO toVO(LearningResource resource, List<LearningResourceBlock> blocks, AuthUser actor) {
        return toVO(resource, blocks, actor, taskFor(resource));
    }

    private ResourceVO toVO(LearningResource resource, List<LearningResourceBlock> blocks, AuthUser actor,
                            java.util.Optional<DocumentImportTask> task) {
        return toVO(resource, blocks, actor, task, null);
    }

    private ResourceVO toVO(LearningResource resource, List<LearningResourceBlock> blocks, AuthUser actor,
                            java.util.Optional<DocumentImportTask> task, ResourceVO.ReadingBookmarkVO readingBookmark) {
        List<ResourceBlockVO> blockVOs = new ArrayList<>();

        for (LearningResourceBlock block : blocks) {
            List<String> keyPoints = parseJsonArray(block.getKeyPointsJson());
            List<String> examples = parseJsonArray(block.getExamplesJson());
            List<ResourceBlockVO.WorkedExampleVO> workedExamples = parseWorkedExamples(block.getWorkedExamplesJson());
            List<ResourceBlockVO.BlockImageVO> images = parseBlockImages(block.getImagesJson());

            blockVOs.add(new ResourceBlockVO(
                    block.getId(),
                    block.getResourceId(),
                    block.getTitle(),
                    block.getSummary(),
                    block.getContentMarkdown(),
                    keyPoints,
                    examples,
                    workedExamples,
                    images,
                    block.getSort(),
                    block.getPageRange()
            ));
        }

        boolean canEdit = canEdit(resource, actor, task);
        boolean canDownloadSource = canDownloadSource(resource, actor, task);
        boolean rawMarkdown = task
                .map(t -> com.example.learning.document.service.MarkdownResourceParser.isMarkdownFile(
                        t.getFileType(), t.getFileName()))
                .orElse(false);
        return new ResourceVO(
                resource.getId(),
                resource.getSubjectId(),
                resource.getCategoryId(),
                resource.getTitle(),
                resource.getSummary(),
                canDownloadSource ? resource.getStoredFileId() : null,
                canEdit,
                canDownloadSource,
                resource.getStatus(),
                blockVOs,
                resource.getCreatedAt(),
                resource.getUpdatedAt(),
                readingBookmark,
                rawMarkdown
        );
    }

    private List<LearningResourceExtractionResult.WorkedExample> sanitizeWorkedExamples(
            List<LearningResourceExtractionResult.WorkedExample> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<LearningResourceExtractionResult.WorkedExample> clean = new ArrayList<>();
        for (LearningResourceExtractionResult.WorkedExample item : raw) {
            if (item == null || item.getPrompt() == null || item.getPrompt().isBlank()) {
                continue;
            }
            clean.add(new LearningResourceExtractionResult.WorkedExample(
                    blankToNull(item.getTitle()),
                    item.getPrompt().trim(),
                    blankToNull(item.getSolution()),
                    blankToNull(item.getAnswer())
            ));
        }
        return clean;
    }

    private List<LearningResourceExtractionResult.BlockImage> validateAndNormalizeImages(
            List<LearningResourceExtractionResult.BlockImage> raw,
            Map<Long, DocumentImportAsset> allowedAssets,
            Set<Long> referencedAssetFileIds) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<LearningResourceExtractionResult.BlockImage> clean = new ArrayList<>();
        Set<Long> seenInBlock = new LinkedHashSet<>();
        for (LearningResourceExtractionResult.BlockImage item : raw) {
            if (item == null) {
                continue;
            }
            Long fileId = item.getStoredFileId();
            if (fileId == null || (importAssetRepository != null && !allowedAssets.containsKey(fileId))) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "学习资源引用了不属于当前导入任务的图片");
            }
            if (!seenInBlock.add(fileId)) {
                continue;
            }
            DocumentImportAsset asset = allowedAssets.get(fileId);
            referencedAssetFileIds.add(fileId);
            String caption = blankToNull(item.getCaption());
            Integer pageNo = asset != null ? asset.getPageNo() : item.getPageNo();
            if (caption == null) {
                caption = pageNo != null ? "第 " + pageNo + " 页配图" : "讲义配图";
            }
            clean.add(new LearningResourceExtractionResult.BlockImage(
                    asset != null ? asset.getAssetKey() : item.getAssetKey(),
                    fileId,
                    caption,
                    pageNo,
                    asset != null ? asset.getWidth() : item.getWidth(),
                    asset != null ? asset.getHeight() : item.getHeight()
            ));
        }
        return clean;
    }

    private boolean canEdit(LearningResource resource, AuthUser actor,
                            java.util.Optional<DocumentImportTask> task) {
        if (actor == null) {
            return false;
        }
        if (isReviewerOrAdmin(actor)) {
            return true;
        }
        if (resource.getStatus() == ResourceStatus.PUBLISHED) {
            return false;
        }
        return task
                .map(importTask -> actor.id().equals(importTask.getOwnerUserId()))
                .orElse(false);
    }

    private boolean canRead(LearningResource resource, AuthUser actor,
                            java.util.Optional<DocumentImportTask> task) {
        return actor != null && (resource.getStatus() == ResourceStatus.PUBLISHED || canEdit(resource, actor, task));
    }

    private boolean canDownloadSource(LearningResource resource, AuthUser actor,
                                      java.util.Optional<DocumentImportTask> task) {
        if (actor == null || resource.getStoredFileId() == null) {
            return false;
        }
        if (isReviewerOrAdmin(actor)) {
            return true;
        }
        return task
                .map(importTask -> actor.id().equals(importTask.getOwnerUserId()))
                .orElse(false);
    }

    private java.util.Optional<DocumentImportTask> taskFor(LearningResource resource) {
        if (resource.getTaskId() == null) {
            return java.util.Optional.empty();
        }
        return taskRepository.findById(resource.getTaskId());
    }

    private boolean isReviewerOrAdmin(AuthUser actor) {
        return "ROLE_ADMIN".equals(actor.role()) || "ROLE_REVIEWER".equals(actor.role());
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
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

    private List<ResourceBlockVO.WorkedExampleVO> parseWorkedExamples(String json) {
        if (json == null || json.isEmpty()) {
            return List.of();
        }
        try {
            List<LearningResourceExtractionResult.WorkedExample> raw = objectMapper.readValue(
                    json,
                    objectMapper.getTypeFactory().constructCollectionType(
                            List.class, LearningResourceExtractionResult.WorkedExample.class));
            return raw.stream()
                    .filter(item -> item != null && item.getPrompt() != null && !item.getPrompt().isBlank())
                    .map(item -> new ResourceBlockVO.WorkedExampleVO(
                            item.getTitle(), item.getPrompt(), item.getSolution(), item.getAnswer()))
                    .toList();
        } catch (JsonProcessingException e) {
            log.warn("解析例题JSON失败: {}", json, e);
            return List.of();
        }
    }

    private List<ResourceBlockVO.BlockImageVO> parseBlockImages(String json) {
        if (json == null || json.isEmpty()) {
            return List.of();
        }
        try {
            List<LearningResourceExtractionResult.BlockImage> raw = objectMapper.readValue(
                    json,
                    objectMapper.getTypeFactory().constructCollectionType(
                            List.class, LearningResourceExtractionResult.BlockImage.class));
            return raw.stream()
                    .filter(item -> item != null && item.getStoredFileId() != null)
                    .map(item -> new ResourceBlockVO.BlockImageVO(
                            item.getStoredFileId(),
                            "/api/files/" + item.getStoredFileId() + "/download?inline=true",
                            item.getCaption(),
                            item.getPageNo(),
                            item.getWidth(),
                            item.getHeight(),
                            item.getAssetKey()))
                    .toList();
        } catch (JsonProcessingException e) {
            log.warn("解析配图JSON失败: {}", json, e);
            return List.of();
        }
    }
}
