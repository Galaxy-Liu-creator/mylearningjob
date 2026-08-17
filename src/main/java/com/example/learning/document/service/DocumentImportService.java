package com.example.learning.document.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.ai.dto.QuestionBankExtractionResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.config.AsyncConfig;
import com.example.learning.document.entity.DocumentChunk;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.FileStorage;
import com.example.learning.file.service.StoredFileService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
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

    @org.springframework.beans.factory.annotation.Autowired
    public DocumentImportService(DocumentImportTaskRepository taskRepository,
                                 DocumentChunkRepository chunkRepository,
                                 DocumentParserService parserService,
                                 AiExtractionService aiExtractionService,
                                 ObjectMapper objectMapper,
                                 @Qualifier(AsyncConfig.AI_CHUNK_EXECUTOR) Executor aiChunkExecutor,
                                 StoredFileService storedFileService,
                                 FileStorage fileStorage,
                                 ImportTaskAuditService auditService) {
        this.taskRepository = taskRepository;
        this.chunkRepository = chunkRepository;
        this.parserService = parserService;
        this.aiExtractionService = aiExtractionService;
        this.objectMapper = objectMapper;
        this.aiChunkExecutor = aiChunkExecutor;
        this.storedFileService = storedFileService;
        this.fileStorage = fileStorage;
        this.auditService = auditService;
    }

    DocumentImportService(DocumentImportTaskRepository taskRepository,
                          DocumentChunkRepository chunkRepository,
                          DocumentParserService parserService,
                          AiExtractionService aiExtractionService,
                          ObjectMapper objectMapper,
                          Executor aiChunkExecutor) {
        this(taskRepository, chunkRepository, parserService, aiExtractionService, objectMapper, aiChunkExecutor,
                null, null, null);
    }

    /** 正在后台抽取的任务，防重复触发 */
    private final Set<Long> runningExtractions = ConcurrentHashMap.newKeySet();

    /**
     * 创建导入任务
     */
    @Transactional
    public DocumentImportTask createTask(String fileName, String fileUrl, ImportType importType,
                                          Long subjectId, Long categoryId) {
        return createTask(fileName, fileUrl, importType, subjectId, categoryId, null);
    }

    @Transactional
    public DocumentImportTask createTask(String fileName, String fileUrl, ImportType importType,
                                          Long subjectId, Long categoryId, Long ownerUserId) {
        DocumentImportTask task = new DocumentImportTask();
        task.setFileName(fileName);
        task.setFileUrl(fileUrl);
        task.setImportType(importType);
        task.setSubjectId(subjectId);
        task.setCategoryId(categoryId);
        task.setOwnerUserId(ownerUserId);
        task.setStatus(TaskStatus.UPLOADED);

        return taskRepository.save(task);
    }

    @Transactional
    public DocumentImportTask createTask(String fileName, Long storedFileId, ImportType importType,
                                         Long subjectId, Long categoryId, Long ownerUserId) {
        if (ownerUserId == null) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        StoredFile stored = storedFileService.requireSafe(storedFileId, ownerUserId,
                StoredFile.Purpose.IMPORT_DOCUMENT, false);
        DocumentImportTask task = new DocumentImportTask();
        task.setFileName(fileName == null || fileName.isBlank() ? stored.getOriginalName() : fileName);
        task.setStoredFileId(stored.getId());
        task.setFileUrl("/api/files/" + stored.getId() + "/download");
        task.setFileType(stored.getDetectedMediaType());
        task.setImportType(importType);
        task.setSubjectId(subjectId);
        task.setCategoryId(categoryId);
        task.setOwnerUserId(ownerUserId);
        task.setStatus(TaskStatus.UPLOADED);
        DocumentImportTask saved = taskRepository.save(task);
        storedFileService.retain(storedFileId, ownerUserId);
        audit(saved.getId(), ownerUserId, "CREATE", null, saved.getStatus().name());
        return saved;
    }

    /**
     * 解析文档。
     * 注意：不加 @Transactional —— 失败时需要把 FAILED 状态落库，
     * 若整个方法在一个事务里，抛异常会连同状态更新一起回滚。
     */
    void parseDocument(Long taskId, String uploadDir) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));
        Path filePath = resolveUploadPath(uploadDir, task.getFileUrl());

        parseAtPath(task, filePath, task.getOwnerUserId());
    }

    public void parseDocument(Long taskId, Long actorId, boolean admin) {
        DocumentImportTask task = getTaskForActor(taskId, actorId, admin);
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "旧版文件引用不能继续解析，请重新上传");
        }
        StoredFile stored = storedFileService.requireSafe(task.getStoredFileId(), actorId,
                StoredFile.Purpose.IMPORT_DOCUMENT, admin);
        parseAtPath(task, fileStorage.path(stored.getStorageKey()), actorId);
    }

    private void parseAtPath(DocumentImportTask task, Path filePath, Long actorId) {
        Long taskId = task.getId();

        try {
            // 更新状态为解析中
            task.setStatus(TaskStatus.PARSING);
            taskRepository.save(task);

            // 使用Tika解析文档
            String extractedText = parserService.parseDocument(filePath.toString());

            // 保存提取的文本
            task.setExtractedText(extractedText);
            task.setStatus(TaskStatus.AI_EXTRACTING);
            taskRepository.save(task);
            if (actorId != null) {
                audit(taskId, actorId, "PARSE", "UPLOADED", "AI_EXTRACTING");
            }

            log.info("文档解析完成, taskId={}, 文本长度={}", taskId, extractedText.length());
        } catch (Exception e) {
            log.error("文档解析失败, taskId={}", taskId, e);
            task.setStatus(TaskStatus.FAILED);
            task.setErrorMessage(e.getMessage());
            taskRepository.save(task);
            throw new BusinessException(ErrorCode.PARSE_FAILED, e.getMessage());
        }
    }

    static Path resolveUploadPath(String uploadDir, String fileUrl) {
        if (fileUrl == null || !fileUrl.startsWith("/upload/")) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "文件地址非法");
        }

        String relativeValue = fileUrl.substring("/upload/".length()).replace('\\', '/');
        Path relativePath;
        try {
            relativePath = Path.of(relativeValue).normalize();
        } catch (RuntimeException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "文件地址非法");
        }

        Path uploadRoot = Path.of(uploadDir).toAbsolutePath().normalize();
        Path resolved = uploadRoot.resolve(relativePath).normalize();
        if (relativeValue.isBlank() || relativePath.isAbsolute() || !resolved.startsWith(uploadRoot)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "文件地址非法");
        }
        return resolved;
    }

    /**
     * 触发 AI 抽取前的校验与状态落库（同步执行，HTTP 响应立即可见 AI_EXTRACTING 状态）。
     */
    void prepareAiExtract(Long taskId) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));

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

    public void prepareAiExtract(Long taskId, Long actorId, boolean admin) {
        getTaskForActor(taskId, actorId, admin);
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
     * AI抽取（同步核心逻辑）。超长文本自动分块（落 document_chunk 表）并行抽取后合并。
     * 注意：不加 @Transactional，原因同 parseDocument —— 保证失败状态能落库。
     */
    void aiExtract(Long taskId, String subjectName) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));

        if (task.getExtractedText() == null || task.getExtractedText().isEmpty()) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "文档尚未解析");
        }

        try {
            String text = task.getExtractedText();
            String aiResultJson;

            if (task.getImportType() == ImportType.QUESTION_BANK) {
                QuestionBankExtractionResult result = text.length() <= SINGLE_SHOT_LIMIT
                        ? aiExtractionService.extractQuestions(text, subjectName)
                        : extractQuestionsChunked(task, subjectName);
                aiResultJson = objectMapper.writeValueAsString(result);
            } else {
                LearningResourceExtractionResult result = text.length() <= SINGLE_SHOT_LIMIT
                        ? aiExtractionService.extractLearningResource(text, subjectName)
                        : extractResourceChunked(task, subjectName);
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
    private QuestionBankExtractionResult extractQuestionsChunked(DocumentImportTask task, String subjectName) {
        List<String> chunks = persistChunks(task.getId(), task.getExtractedText());
        List<QuestionBankExtractionResult> parts = extractChunksParallel(chunks, task.getId(), "题目抽取",
                chunk -> aiExtractionService.extractQuestions(chunk, subjectName));
        return mergeQuestionResults(parts, subjectName);
    }

    /** 分块提炼学习资源：各块并行调 AI，板块按块顺序拼接 */
    private LearningResourceExtractionResult extractResourceChunked(DocumentImportTask task, String subjectName) {
        List<String> chunks = persistChunks(task.getId(), task.getExtractedText());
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
     * 查询任务
     */
    public DocumentImportTask getTask(Long taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));
    }

    public DocumentImportTask getTaskForActor(Long taskId, Long actorUserId, boolean admin) {
        DocumentImportTask task = getTask(taskId);
        if (!admin && (task.getOwnerUserId() == null || !task.getOwnerUserId().equals(actorUserId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return task;
    }

    /**
     * 查询学科下的所有任务
     */
    public List<DocumentImportTask> getTasksBySubject(Long subjectId) {
        return taskRepository.findBySubjectIdOrderByCreatedAtDesc(subjectId);
    }

    public List<DocumentImportTask> getTasksBySubjectForActor(Long subjectId, Long actorUserId, boolean admin) {
        return admin
                ? getTasksBySubject(subjectId)
                : taskRepository.findBySubjectIdAndOwnerUserIdOrderByCreatedAtDesc(subjectId, actorUserId);
    }

    @Transactional
    public DocumentImportTask updatePreview(Long taskId, Long actorUserId, boolean admin,
                                            Long expectedVersion, String aiResult) {
        DocumentImportTask task = getTaskForActor(taskId, actorUserId, admin);
        if (task.getStatus() != TaskStatus.REVIEWING) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "仅待审核任务可以修改预览");
        }
        if (!task.getVersion().equals(expectedVersion)) {
            throw new BusinessException(ErrorCode.CONFLICT, "任务已被其他操作更新，请刷新后重试");
        }
        try {
            objectMapper.readTree(aiResult);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "预览数据不是有效 JSON");
        }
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
        if (task.getStatus() != TaskStatus.REVIEWING) {
            throw new BusinessException(ErrorCode.CONFLICT, "任务状态已变化，不能重复发布");
        }
        task.setStatus(TaskStatus.PUBLISHED);
        task.setReviewerUserId(reviewerId);
        task.setPublishedAt(java.time.LocalDateTime.now());
        taskRepository.save(task);
        audit(taskId, reviewerId, "PUBLISH", "REVIEWING", "PUBLISHED");
    }

    void markAsPublished(Long taskId) {
        DocumentImportTask task = getTask(taskId);
        task.setStatus(TaskStatus.PUBLISHED);
        taskRepository.save(task);
    }

    private void audit(Long taskId, Long actorId, String action, String before, String after) {
        if (auditService != null && actorId != null) {
            auditService.record(taskId, actorId, action, before, after, null);
        }
    }
}
