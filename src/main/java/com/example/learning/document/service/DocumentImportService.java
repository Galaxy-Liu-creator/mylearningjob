package com.example.learning.document.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.ai.dto.QuestionBankExtractionResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.config.AsyncConfig;
import com.example.learning.document.entity.DocumentChunk;
import com.example.learning.document.entity.DocumentImportAsset;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportAssetRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.FileStorage;
import com.example.learning.file.service.StoredFileService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Function;

/**
 * 文档导入任务服务
 */
@Service
@Slf4j
public class DocumentImportService {

    /** 超过该长度的文本走分块抽取（约等于单次请求可稳妥处理的字符量） */
    static final int SINGLE_SHOT_LIMIT = 12000;
    /** 分块目标大小（按段落边界聚合） */
    static final int CHUNK_SIZE = 8000;

    private final DocumentImportTaskRepository taskRepository;
    private final DocumentChunkRepository chunkRepository;
    private final DocumentParserService parserService;
    private final AiExtractionService aiExtractionService;
    private final ObjectMapper objectMapper;
    private final Executor aiChunkExecutor;
    private final StoredFileService storedFileService;
    private final FileStorage fileStorage;
    private final ImportTaskAuditService auditService;
    private final DocumentImportAssetRepository assetRepository;

    @org.springframework.beans.factory.annotation.Autowired
    public DocumentImportService(DocumentImportTaskRepository taskRepository,
                                 DocumentChunkRepository chunkRepository,
                                 DocumentParserService parserService,
                                 AiExtractionService aiExtractionService,
                                 ObjectMapper objectMapper,
                                 @Qualifier(AsyncConfig.AI_CHUNK_EXECUTOR) Executor aiChunkExecutor,
                                 StoredFileService storedFileService,
                                 FileStorage fileStorage,
                                 ImportTaskAuditService auditService,
                                 DocumentImportAssetRepository assetRepository) {
        this.taskRepository = taskRepository;
        this.chunkRepository = chunkRepository;
        this.parserService = parserService;
        this.aiExtractionService = aiExtractionService;
        this.objectMapper = objectMapper;
        this.aiChunkExecutor = aiChunkExecutor;
        this.storedFileService = storedFileService;
        this.fileStorage = fileStorage;
        this.auditService = auditService;
        this.assetRepository = assetRepository;
    }

    /** 兼容历史单元测试 9 参构造。 */
    public DocumentImportService(DocumentImportTaskRepository taskRepository,
                                 DocumentChunkRepository chunkRepository,
                                 DocumentParserService parserService,
                                 AiExtractionService aiExtractionService,
                                 ObjectMapper objectMapper,
                                 Executor aiChunkExecutor,
                                 StoredFileService storedFileService,
                                 FileStorage fileStorage,
                                 ImportTaskAuditService auditService) {
        this(taskRepository, chunkRepository, parserService, aiExtractionService, objectMapper,
                aiChunkExecutor, storedFileService, fileStorage, auditService, null);
    }

    /** 正在后台抽取的任务，防重复触发 */
    private final Set<Long> runningExtractions = ConcurrentHashMap.newKeySet();

    @Transactional
    public DocumentImportTask createTask(String fileName, Long storedFileId, ImportType importType,
                                         Long subjectId, Long categoryId, Long ownerUserId) {
        if (ownerUserId == null) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        StoredFile stored = storedFileService.requireSafeAndRetainForReference(storedFileId, ownerUserId,
                StoredFile.Purpose.IMPORT_DOCUMENT, false);
        if (taskRepository.existsByStoredFileId(stored.getId())) {
            throw new BusinessException(ErrorCode.CONFLICT, "该文件已创建导入任务");
        }
        String resolvedFileName = fileName == null || fileName.isBlank() ? stored.getOriginalName() : fileName;
        if (importType == ImportType.QUESTION_BANK
                && MarkdownResourceParser.isMarkdownFile(stored.getDetectedMediaType(), resolvedFileName)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "Markdown 文件仅支持作为「学习资源」直接导入");
        }
        DocumentImportTask task = new DocumentImportTask();
        task.setFileName(resolvedFileName);
        task.setStoredFileId(stored.getId());
        task.setFileType(stored.getDetectedMediaType());
        task.setImportType(importType);
        task.setSubjectId(subjectId);
        task.setCategoryId(categoryId);
        task.setOwnerUserId(ownerUserId);
        task.setStatus(TaskStatus.UPLOADED);
        DocumentImportTask saved;
        try {
            saved = taskRepository.saveAndFlush(task);
        } catch (DataIntegrityViolationException ex) {
            if (isDataTruncation(ex)) {
                throw ex;
            }
            throw new BusinessException(ErrorCode.CONFLICT, "该文件已创建导入任务");
        }
        audit(saved.getId(), ownerUserId, "CREATE", null, saved.getStatus().name());
        return saved;
    }

    public void parseDocument(Long taskId, Long actorId, boolean reviewerOrAdmin) {
        DocumentImportTask task = getTaskForActor(taskId, actorId, reviewerOrAdmin);
        requireNotArchived(task);
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "旧版文件引用不能继续解析，请重新上传");
        }
        StoredFile stored = storedFileService.requireSafe(task.getStoredFileId(), actorId,
                StoredFile.Purpose.IMPORT_DOCUMENT, reviewerOrAdmin);
        parseAtPath(task, fileStorage.path(stored.getStorageKey()), actorId);
    }

    private void parseAtPath(DocumentImportTask task, Path filePath, Long actorId) {
        Long taskId = task.getId();

        // 本方法刻意不带 @Transactional（失败状态必须落库），因此每次 save 都是独立事务，
        // 传入的实体是游离态：save() 走 merge，返回的才是带新 version 的受管实例。
        // 丢弃返回值继续用原引用，第二次 save 必然 StaleObjectStateException——
        // V10 给 document_import_task 加上 version 之后，解析步骤就一直是坏的。
        DocumentImportTask current = task;
        try {
            current.setStatus(TaskStatus.PARSING);
            current = taskRepository.save(current);

            if (isMarkdownLearningResource(current)) {
                String markdownText = parserService.readMarkdownText(filePath.toFile());
                if (markdownText.isBlank()) {
                    throw new BusinessException(ErrorCode.PARSE_FAILED, "Markdown 文件内容为空");
                }
                if (assetRepository != null) {
                    assetRepository.deleteByTaskId(taskId);
                }
                // 仍然切块写入 document_chunk，保障发布后学科 AI 助教可直接检索该 Markdown 讲义
                persistChunks(taskId, markdownText);
                LearningResourceExtractionResult directResult = MarkdownResourceParser.parse(
                        markdownText, current.getFileName(), null);
                String directJson = objectMapper.writeValueAsString(directResult);

                current.setExtractedText(markdownText);
                current.setAiResult(directJson);
                current.setErrorMessage(null);
                current.setStatus(TaskStatus.REVIEWING);
                current = taskRepository.save(current);
                if (actorId != null) {
                    audit(taskId, actorId, "PARSE", "UPLOADED", "REVIEWING");
                }
                log.info("Markdown 讲义直通解析完成（已跳过AI抽取）, taskId={}, 文本长度={}, 章节数={}",
                        taskId, markdownText.length(), directResult.getBlocks().size());
                return;
            }

            String extractedText;
            int extractedImages = 0;
            if (current.getImportType() == ImportType.LEARNING_RESOURCE) {
                ParsedDocument parsed = parserService.parseRichDocument(filePath.toString(), current.getFileType());
                extractedText = parsed.structuredText();
                if (assetRepository != null) {
                    assetRepository.deleteByTaskId(taskId);
                    Long assetOwner = current.getOwnerUserId() != null ? current.getOwnerUserId() : actorId;
                    for (ParsedDocument.ExtractedImage img : parsed.images()) {
                        StoredFile derived = storedFileService.storeDerivedImage(assetOwner, img.bytes(), img.fileName());
                        DocumentImportAsset asset = new DocumentImportAsset();
                        asset.setTaskId(taskId);
                        asset.setAssetKey(img.assetKey());
                        asset.setStoredFileId(derived.getId());
                        asset.setPageNo(img.pageNo());
                        asset.setWidth(img.width());
                        asset.setHeight(img.height());
                        assetRepository.save(asset);
                        extractedImages++;
                    }
                }
            } else {
                extractedText = parserService.parseDocument(filePath.toString());
            }

            // 保存提取的文本
            current.setExtractedText(extractedText);
            current.setStatus(TaskStatus.AI_EXTRACTING);
            current = taskRepository.save(current);
            if (actorId != null) {
                audit(taskId, actorId, "PARSE", "UPLOADED", "AI_EXTRACTING");
            }

            log.info("文档解析完成, taskId={}, 文本长度={}, 提取图片数={}", taskId, extractedText.length(), extractedImages);
        } catch (Exception e) {
            log.error("文档解析失败, taskId={}", taskId, e);
            // 重新读取而不是复用 current：异常可能就发生在 save 之后，此时 current 已过期，
            // 用它写 FAILED 会再抛一次版本冲突，把真正的失败原因盖掉。
            taskRepository.findById(taskId).ifPresent(latest -> {
                latest.setStatus(TaskStatus.FAILED);
                latest.setErrorMessage(e.getMessage());
                taskRepository.save(latest);
            });
            throw new BusinessException(ErrorCode.PARSE_FAILED, e.getMessage());
        }
    }

    /**
     * 触发 AI 抽取前的校验与状态落库（同步执行，HTTP 响应立即可见 AI_EXTRACTING 状态）。
     */
    void prepareAiExtract(Long taskId) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));
        requireNotArchived(task);

        if (task.getExtractedText() == null || task.getExtractedText().isEmpty()) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "文档尚未解析");
        }
        if (runningExtractions.contains(taskId)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "AI 抽取进行中，请稍候");
        }

        task.setStatus(TaskStatus.AI_EXTRACTING);
        task.setErrorMessage(null);
        taskRepository.save(task);
    }

    public void prepareAiExtract(Long taskId, Long actorId, boolean reviewerOrAdmin) {
        DocumentImportTask task = getTaskForActor(taskId, actorId, reviewerOrAdmin);
        requireNotArchived(task);
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "历史导入任务已冻结，不能继续抽取");
        }
        prepareAiExtract(taskId);
        audit(taskId, actorId, "AI_EXTRACT_START", null, "AI_EXTRACTING");
    }

    /**
     * 后台执行 AI 抽取（最长可达数分钟）。失败状态已由 {@link #aiExtract} 落库，
     * 这里吞掉异常避免污染异步线程日志语义；前端通过轮询任务状态感知结果。
     */
    @Async(AsyncConfig.AI_EXECUTOR)
    void aiExtractAsync(Long taskId, String subjectName) {
        aiExtractAsync(taskId, subjectName, null);
    }

    @Async(AsyncConfig.AI_EXECUTOR)
    public void aiExtractAsync(Long taskId, String subjectName, Long actorId) {
        if (!runningExtractions.add(taskId)) {
            log.warn("任务已在抽取中，忽略重复触发, taskId={}", taskId);
            return;
        }
        try {
            aiExtract(taskId, subjectName);
            if (actorId != null) {
                audit(taskId, actorId, "AI_EXTRACT_COMPLETE", "AI_EXTRACTING", "REVIEWING");
            }
        } catch (Exception e) {
            log.error("后台AI抽取失败, taskId={}: {}", taskId, e.getMessage());
        } finally {
            runningExtractions.remove(taskId);
        }
    }

    /**
     * AI抽取（同步核心逻辑）。
     * 无论文档长短均切块落 {@code document_chunk} 表（供已发布后的 RAG 全文检索，消除短文档原文检索盲区）；
     * 短文本（≤ {@link #SINGLE_SHOT_LIMIT}）仍保持单次 AI 抽取，超长文本按块并行抽取后合并。
     * 注意：不加 @Transactional，原因同 parseDocument —— 保证失败状态能落库。
     */
    void aiExtract(Long taskId, String subjectName) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));
        requireNotArchived(task);

        if (task.getExtractedText() == null || task.getExtractedText().isEmpty()) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "文档尚未解析");
        }

        try {
            String text = task.getExtractedText();
            // 统一落库切片（先清旧切片保证重试幂等）；未发布前 FulltextRetriever 会按 PUBLISHED 过滤，不会提前暴露
            List<String> chunks = persistChunks(task.getId(), text);
            String aiResultJson;

            if (task.getImportType() == ImportType.QUESTION_BANK) {
                QuestionBankExtractionResult result = text.length() <= SINGLE_SHOT_LIMIT
                        ? aiExtractionService.extractQuestions(text, subjectName)
                        : extractQuestionsChunked(task, chunks, subjectName);
                aiResultJson = objectMapper.writeValueAsString(result);
            } else if (isMarkdownLearningResource(task)) {
                LearningResourceExtractionResult result = MarkdownResourceParser.parse(
                        text, task.getFileName(), subjectName);
                aiResultJson = objectMapper.writeValueAsString(result);
            } else {
                LearningResourceExtractionResult result = text.length() <= SINGLE_SHOT_LIMIT
                        ? aiExtractionService.extractLearningResource(text, subjectName)
                        : extractResourceChunked(task, chunks, subjectName);
                resolveResourceAssets(taskId, result);
                aiResultJson = objectMapper.writeValueAsString(result);
            }

            // 保存AI抽取结果
            task.setAiResult(aiResultJson);
            task.setStatus(TaskStatus.REVIEWING);
            taskRepository.save(task);

            log.info("AI抽取完成, taskId={}", taskId);
        } catch (JsonProcessingException e) {
            log.error("序列化AI结果失败, taskId={}", taskId, e);
            task.setStatus(TaskStatus.FAILED);
            task.setErrorMessage("序列化AI结果失败");
            taskRepository.save(task);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "序列化AI结果失败");
        } catch (Exception e) {
            log.error("AI抽取失败, taskId={}", taskId, e);
            task.setStatus(TaskStatus.FAILED);
            task.setErrorMessage(e.getMessage());
            taskRepository.save(task);
            throw new BusinessException(ErrorCode.AI_EXTRACT_FAILED, e.getMessage());
        }
    }

    /** 分块抽取题库：各块并行调 AI，按章节名合并；允许个别块失败，但要求至少一块成功 */
    private QuestionBankExtractionResult extractQuestionsChunked(DocumentImportTask task, List<String> chunks,
                                                                 String subjectName) {
        List<QuestionBankExtractionResult> parts = extractChunksParallel(chunks, task.getId(), "题目抽取",
                chunk -> aiExtractionService.extractQuestions(chunk, subjectName));
        return mergeQuestionResults(parts, subjectName);
    }

    /** 分块提炼学习资源：各块并行调 AI，板块按块顺序拼接 */
    private LearningResourceExtractionResult extractResourceChunked(DocumentImportTask task, List<String> chunks,
                                                                    String subjectName) {
        List<LearningResourceExtractionResult> parts = extractChunksParallel(chunks, task.getId(), "资源提炼",
                chunk -> aiExtractionService.extractLearningResource(chunk, subjectName));
        return mergeResourceResults(parts, subjectName, task.getFileName());
    }

    /**
     * 并行抽取所有分块：提交到 aiChunkExecutor（线程数即并发上限，防服务商限流），
     * 总耗时从"各块之和"降为"最慢一块"。按提交顺序收集结果保证合并顺序稳定；
     * 保留"允许个别块失败"的语义，全部失败才抛错。
     */
    private <T> List<T> extractChunksParallel(List<String> chunks, Long taskId, String label,
                                              Function<String, T> extractor) {
        List<CompletableFuture<T>> futures = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            final int index = i;
            futures.add(CompletableFuture.supplyAsync(() -> {
                log.info("分块{} {}/{}, taskId={}", label, index + 1, chunks.size(), taskId);
                return extractor.apply(chunks.get(index));
            }, aiChunkExecutor));
        }

        List<T> parts = new ArrayList<>(futures.size());
        int failed = 0;
        for (int i = 0; i < futures.size(); i++) {
            try {
                parts.add(futures.get(i).join());
            } catch (Exception e) {
                failed++;
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                log.warn("分块{} {}/{} 失败, taskId={}: {}", label, i + 1, futures.size(), taskId, cause.getMessage());
            }
        }
        requireAnySuccess(parts.size(), failed);
        return parts;
    }

    private void requireAnySuccess(int succeeded, int failed) {
        if (succeeded == 0) {
            throw new BusinessException(ErrorCode.AI_EXTRACT_FAILED, "全部 " + failed + " 个分块抽取失败");
        }
        if (failed > 0) {
            log.warn("分块抽取部分失败: 成功 {} 块, 失败 {} 块", succeeded, failed);
        }
    }

    /** 切块并落库（先清旧切片，保证重试幂等） */
    private List<String> persistChunks(Long taskId, String text) {
        chunkRepository.deleteByTaskId(taskId);
        List<String> chunks = TextChunker.split(text, CHUNK_SIZE);
        for (int i = 0; i < chunks.size(); i++) {
            DocumentChunk chunk = new DocumentChunk();
            chunk.setTaskId(taskId);
            chunk.setChunkIndex(i);
            chunk.setContent(chunks.get(i));
            chunk.setTokenCount(chunks.get(i).length());
            chunkRepository.save(chunk);
        }
        log.info("文本分块完成, taskId={}, 总长度={}, 块数={}", taskId, text.length(), chunks.size());
        return chunks;
    }

    /** 按章节名合并多块的抽取结果（知识点去重，题目顺序追加） */
    private QuestionBankExtractionResult mergeQuestionResults(List<QuestionBankExtractionResult> parts,
                                                              String subjectName) {
        Map<String, QuestionBankExtractionResult.Chapter> byName = new LinkedHashMap<>();
        for (QuestionBankExtractionResult part : parts) {
            if (part == null || part.getChapters() == null) {
                continue;
            }
            for (QuestionBankExtractionResult.Chapter chapter : part.getChapters()) {
                String name = chapter.getName() == null || chapter.getName().isBlank()
                        ? "未分组" : chapter.getName().trim();
                QuestionBankExtractionResult.Chapter merged = byName.computeIfAbsent(name,
                        k -> new QuestionBankExtractionResult.Chapter(k, new ArrayList<>(), new ArrayList<>()));
                if (chapter.getKnowledgePoints() != null) {
                    chapter.getKnowledgePoints().stream()
                            .filter(kp -> !merged.getKnowledgePoints().contains(kp))
                            .forEach(merged.getKnowledgePoints()::add);
                }
                if (chapter.getQuestions() != null) {
                    merged.getQuestions().addAll(chapter.getQuestions());
                }
            }
        }
        return new QuestionBankExtractionResult(subjectName, new ArrayList<>(byName.values()));
    }

    /** 合并多块的资源提炼结果：标题取首个非空，板块顺序拼接 */
    private LearningResourceExtractionResult mergeResourceResults(List<LearningResourceExtractionResult> parts,
                                                                  String subjectName, String fallbackTitle) {
        String title = null;
        List<LearningResourceExtractionResult.Block> blocks = new ArrayList<>();
        for (LearningResourceExtractionResult part : parts) {
            if (part == null) {
                continue;
            }
            if (title == null && part.getTitle() != null && !part.getTitle().isBlank()) {
                title = part.getTitle();
            }
            if (part.getBlocks() != null) {
                blocks.addAll(part.getBlocks());
            }
        }
        return new LearningResourceExtractionResult(subjectName, title != null ? title : fallbackTitle, blocks);
    }

    /**
     * 将 AI 输出的配图占位符（如 IMG_1）映射为当前导入任务真实落盘的受控 stored_file_id，
     * 过滤掉 AI 编造的未知占位符或重复引用，防止跨任务/非法文件引用。
     */
    private static final java.util.regex.Pattern INLINE_FIGURE_MARKER_PATTERN =
            java.util.regex.Pattern.compile("\\[\\[(?:图|FIG)\\s*[:：]\\s*(IMG_\\d+)\\s*]]", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern PAGE_RANGE_TOKEN_PATTERN =
            java.util.regex.Pattern.compile("(\\d+)(?:\\s*[-–—~到至]\\s*(\\d+))?");

    void resolveResourceAssets(Long taskId, LearningResourceExtractionResult result) {
        if (result == null || result.getBlocks() == null) {
            return;
        }
        Map<String, DocumentImportAsset> byKey = new LinkedHashMap<>();
        if (assetRepository != null) {
            for (DocumentImportAsset asset : assetRepository.findByTaskIdOrderByIdAsc(taskId)) {
                if (asset.getAssetKey() != null) {
                    byKey.put(asset.getAssetKey().trim().toUpperCase(), asset);
                }
            }
        }

        // 先确定每张图片的最佳归属板块：优先归属 page_range 实际覆盖该图 pageNo 的板块，避免跨页重复盗图
        List<LearningResourceExtractionResult.Block> blocks = result.getBlocks();
        Map<Long, Integer> ownerBlockByFileId = new LinkedHashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            LearningResourceExtractionResult.Block block = blocks.get(i);
            if (block == null || block.getImages() == null) {
                continue;
            }
            for (LearningResourceExtractionResult.BlockImage raw : block.getImages()) {
                if (raw == null || raw.getAssetKey() == null || raw.getAssetKey().isBlank()) {
                    continue;
                }
                DocumentImportAsset asset = byKey.get(raw.getAssetKey().trim().toUpperCase());
                if (asset == null) {
                    continue;
                }
                Long fileId = asset.getStoredFileId();
                boolean inRange = isPageInRange(asset.getPageNo(), block.getPageRange());
                Integer existingIdx = ownerBlockByFileId.get(fileId);
                if (existingIdx == null) {
                    ownerBlockByFileId.put(fileId, i);
                } else {
                    boolean existingInRange = isPageInRange(asset.getPageNo(), blocks.get(existingIdx).getPageRange());
                    if (inRange && !existingInRange) {
                        ownerBlockByFileId.put(fileId, i);
                    }
                }
            }
        }

        for (int i = 0; i < blocks.size(); i++) {
            LearningResourceExtractionResult.Block block = blocks.get(i);
            if (block == null) {
                continue;
            }
            List<LearningResourceExtractionResult.BlockImage> resolved = new ArrayList<>();
            java.util.Set<Long> seenFileIds = new java.util.HashSet<>();
            java.util.Set<String> validKeys = new java.util.HashSet<>();
            if (block.getImages() != null) {
                for (LearningResourceExtractionResult.BlockImage raw : block.getImages()) {
                    if (raw == null || raw.getAssetKey() == null || raw.getAssetKey().isBlank()) {
                        continue;
                    }
                    DocumentImportAsset asset = byKey.get(raw.getAssetKey().trim().toUpperCase());
                    if (asset == null || !seenFileIds.add(asset.getStoredFileId())) {
                        continue;
                    }
                    Integer ownerIdx = ownerBlockByFileId.get(asset.getStoredFileId());
                    if (ownerIdx != null && ownerIdx != i) {
                        continue;
                    }
                    String caption = raw.getCaption() != null && !raw.getCaption().isBlank()
                            ? raw.getCaption().trim()
                            : (asset.getPageNo() != null ? "第 " + asset.getPageNo() + " 页配图" : "讲义配图");
                    resolved.add(new LearningResourceExtractionResult.BlockImage(
                            asset.getAssetKey(),
                            asset.getStoredFileId(),
                            caption,
                            asset.getPageNo(),
                            asset.getWidth(),
                            asset.getHeight()
                    ));
                    validKeys.add(asset.getAssetKey().trim().toUpperCase());
                }
            }
            block.setImages(resolved);
            if (block.getContentMarkdown() != null && !block.getContentMarkdown().isBlank()) {
                block.setContentMarkdown(sanitizeInlineFigureMarkers(block.getContentMarkdown(), validKeys));
            }
        }
    }

    static boolean isPageInRange(Integer pageNo, String pageRange) {
        if (pageNo == null || pageRange == null || pageRange.isBlank()) {
            return false;
        }
        java.util.regex.Matcher matcher = PAGE_RANGE_TOKEN_PATTERN.matcher(pageRange);
        while (matcher.find()) {
            try {
                int start = Integer.parseInt(matcher.group(1));
                int end = matcher.group(2) != null ? Integer.parseInt(matcher.group(2)) : start;
                int lo = Math.min(start, end);
                int hi = Math.max(start, end);
                if (pageNo >= lo && pageNo <= hi) {
                    return true;
                }
            } catch (NumberFormatException ignored) {
                // ignore malformed segment
            }
        }
        return false;
    }

    static String sanitizeInlineFigureMarkers(String markdown, java.util.Set<String> validKeys) {
        java.util.regex.Matcher matcher = INLINE_FIGURE_MARKER_PATTERN.matcher(markdown);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (matcher.find()) {
            String key = matcher.group(1).toUpperCase();
            if (validKeys.contains(key)) {
                matcher.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement("[[图:" + key + "]]"));
            } else {
                matcher.appendReplacement(sb, "");
                changed = true;
            }
        }
        matcher.appendTail(sb);
        if (!changed) {
            return sb.toString();
        }
        return sb.toString().replaceAll("\\n{3,}", "\n\n").strip();
    }

    /** 校验学习资源预览中引用的配图均归属当前导入任务，拒绝伪造跨任务 stored_file_id。 */
    private void validatePreviewResourceAssets(DocumentImportTask task, String aiResult) {
        if (task.getImportType() != ImportType.LEARNING_RESOURCE || assetRepository == null) {
            return;
        }
        LearningResourceExtractionResult parsed;
        try {
            parsed = objectMapper.readValue(aiResult, LearningResourceExtractionResult.class);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "学习资源预览数据结构无效");
        }
        if (parsed == null || parsed.getBlocks() == null) {
            return;
        }
        java.util.Set<Long> allowedFileIds = assetRepository.findByTaskIdOrderByIdAsc(task.getId())
                .stream()
                .map(DocumentImportAsset::getStoredFileId)
                .collect(java.util.stream.Collectors.toSet());
        for (LearningResourceExtractionResult.Block block : parsed.getBlocks()) {
            if (block == null || block.getImages() == null) {
                continue;
            }
            for (LearningResourceExtractionResult.BlockImage img : block.getImages()) {
                if (img == null || img.getStoredFileId() == null || !allowedFileIds.contains(img.getStoredFileId())) {
                    throw new BusinessException(ErrorCode.PARAM_ERROR, "预览引用了不属于当前导入任务的图片");
                }
            }
        }
    }

    /**
     * 查询任务
     */
    public DocumentImportTask getTask(Long taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));
    }

    public DocumentImportTask getTaskForActor(Long taskId, Long actorUserId, boolean reviewerOrAdmin) {
        DocumentImportTask task = getTask(taskId);
        if (!reviewerOrAdmin && (task.getOwnerUserId() == null || !task.getOwnerUserId().equals(actorUserId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return task;
    }

    /**
     * 查询学科下的所有任务
     */
    public List<DocumentImportTask> getTasksBySubject(Long subjectId) {
        return taskRepository.findBySubjectIdAndStatusNotOrderByCreatedAtDesc(subjectId, TaskStatus.ARCHIVED);
    }

    public List<DocumentImportTask> getTasksBySubjectForActor(Long subjectId, Long actorUserId, boolean reviewerOrAdmin) {
        return reviewerOrAdmin
                ? getTasksBySubject(subjectId)
                : taskRepository.findBySubjectIdAndOwnerUserIdAndStatusNotOrderByCreatedAtDesc(
                        subjectId, actorUserId, TaskStatus.ARCHIVED);
    }

    @Transactional
    public DocumentImportTask updatePreview(Long taskId, Long actorUserId, boolean reviewerOrAdmin,
                                            Long expectedVersion, String aiResult) {
        DocumentImportTask task = getTaskForActor(taskId, actorUserId, reviewerOrAdmin);
        requireNotArchived(task);
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "历史导入任务已冻结，不能修改预览");
        }
        if (task.getStatus() != TaskStatus.REVIEWING && task.getStatus() != TaskStatus.REJECTED) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "仅待审核或已驳回任务可以修改预览");
        }
        if (!task.getVersion().equals(expectedVersion)) {
            throw new BusinessException(ErrorCode.CONFLICT, "任务已被其他操作更新，请刷新后重试");
        }
        try {
            objectMapper.readTree(aiResult);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "预览数据不是有效 JSON");
        }
        validatePreviewResourceAssets(task, aiResult);
        task.setAiResult(aiResult);
        DocumentImportTask saved = taskRepository.saveAndFlush(task);
        audit(taskId, actorUserId, "EDIT_PREVIEW", "version=" + expectedVersion,
                "version=" + saved.getVersion());
        return saved;
    }

    /**
     * 标记任务为已发布
     */
    @Transactional
    public void markAsPublished(Long taskId, Long reviewerId) {
        DocumentImportTask task = getTask(taskId);
        requireNotArchived(task);
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "历史导入任务已冻结，不能发布");
        }
        if (task.getStatus() != TaskStatus.REVIEWING) {
            throw new BusinessException(ErrorCode.CONFLICT, "任务状态已变化，不能重复发布");
        }
        task.setStatus(TaskStatus.PUBLISHED);
        task.setReviewerUserId(reviewerId);
        task.setPublishedAt(java.time.LocalDateTime.now());
        taskRepository.save(task);
        audit(taskId, reviewerId, "PUBLISH", "REVIEWING", "PUBLISHED");
    }

    static boolean isMarkdownLearningResource(DocumentImportTask task) {
        return task != null
                && task.getImportType() == ImportType.LEARNING_RESOURCE
                && MarkdownResourceParser.isMarkdownFile(task.getFileType(), task.getFileName());
    }

    private void requireNotArchived(DocumentImportTask task) {
        if (task.getStatus() == TaskStatus.ARCHIVED) {
            throw new BusinessException(ErrorCode.IMPORT_TASK_ARCHIVED);
        }
    }

    private static boolean isDataTruncation(Throwable ex) {
        for (Throwable cur = ex; cur != null; cur = cur.getCause()) {
            if (cur instanceof org.hibernate.exception.DataException || cur instanceof java.sql.DataTruncation) {
                return true;
            }
            if (cur instanceof java.sql.SQLException sql && "22001".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private void audit(Long taskId, Long actorId, String action, String before, String after) {
        if (actorId != null) {
            auditService.record(taskId, actorId, action, before, after, null);
        }
    }

    /** 前端仅用于可见性，任何写操作仍由服务层进行权限与状态校验。 */
    public TaskCapabilities capabilities(DocumentImportTask task, com.example.learning.security.AuthUser actor) {
        boolean reviewerOrAdmin = "ROLE_REVIEWER".equals(actor.role()) || "ROLE_ADMIN".equals(actor.role());
        boolean owner = task.getOwnerUserId() != null && task.getOwnerUserId().equals(actor.id());
        boolean legacyFrozen = task.getStoredFileId() == null || task.getStatus() == TaskStatus.ARCHIVED;
        boolean reviewing = task.getStatus() == TaskStatus.REVIEWING;
        boolean editable = reviewing || task.getStatus() == TaskStatus.REJECTED;
        return new TaskCapabilities(!legacyFrozen && editable && (owner || reviewerOrAdmin),
                !legacyFrozen && reviewing && reviewerOrAdmin && task.getSubjectId() != null, legacyFrozen);
    }

    public record TaskCapabilities(boolean canEdit, boolean canPublish, boolean legacyFrozen) {
    }
}
