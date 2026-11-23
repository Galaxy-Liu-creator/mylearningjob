package com.example.learning.document.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.Result;
import com.example.learning.document.dto.CreateImportTaskRequest;
import com.example.learning.document.dto.ImportTaskVO;
import com.example.learning.document.dto.UpdateImportPreviewRequest;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.service.DocumentImportService;
import com.example.learning.document.service.PublishImportService;
import com.example.learning.security.AuthUser;
import com.example.learning.security.SecurityUtils;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 文档导入Controller
 */
@RestController
@RequestMapping("/api/import-tasks")
@RequiredArgsConstructor
public class DocumentImportController {

    private final DocumentImportService importService;
    private final PublishImportService publishImportService;
    private final SubjectRepository subjectRepository;
    private final com.example.learning.document.service.ImportTargetService targets;
    private final com.example.learning.document.upload.ImportUploadService uploads;

    /**
     * 创建导入任务
     */
    @PostMapping
    public Result<ImportTaskVO> createTask(@Valid @RequestBody CreateImportTaskRequest request) {
        AuthUser actor = SecurityUtils.currentUser();
        Subject subject = subjectRepository.findById(request.subjectId())
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        if (!Integer.valueOf(1).equals(subject.getStatus())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择启用中的已有学科");
        }
        uploads.validateCategory(request.subjectId(), request.categoryId());
        DocumentImportTask task = importService.createTask(
                request.fileName(),
                request.storedFileId(),
                request.importType(),
                request.subjectId(),
                request.categoryId(),
                actor.id()
        );
        return Result.ok(toVO(task, actor));
    }

    /**
     * 解析文档
     */
    @PostMapping("/{id}/parse")
    public Result<ImportTaskVO> parseDocument(@PathVariable Long id) {
        AuthUser actor = SecurityUtils.currentUser();
        importService.parseDocument(id, actor.id(), isReviewerOrAdmin(actor));
        DocumentImportTask task = requireTaskAccess(id);
        return Result.ok(toVO(task, actor));
    }

    /**
     * AI抽取：校验并置为 AI_EXTRACTING 后立即返回，抽取在后台线程执行，
     * 前端轮询 GET /{id}/preview 直到 REVIEWING / FAILED。
     */
    @PostMapping("/{id}/ai-extract")
    public Result<ImportTaskVO> aiExtract(@PathVariable Long id) {
        AuthUser actor = SecurityUtils.currentUser();
        DocumentImportTask task = importService.getTaskForActor(id, actor.id(), isReviewerOrAdmin(actor));
        importService.prepareAiExtract(id, actor.id(), isReviewerOrAdmin(actor));
        importService.aiExtractAsync(id, targets.subjectName(task), actor.id());
        return Result.ok(toVO(requireTaskAccess(id), actor));
    }

    /**
     * 查询任务详情（包含预览数据）
     */
    @GetMapping("/{id}/preview")
    public Result<ImportTaskVO> getTaskPreview(@PathVariable Long id) {
        AuthUser actor = SecurityUtils.currentUser();
        DocumentImportTask task = requireTaskAccess(id);
        return Result.ok(toVO(task, actor));
    }

    /**
     * 查询学科下的所有任务
     */
    @GetMapping
    public Result<List<ImportTaskVO>> getTasksBySubject(@RequestParam Long subjectId) {
        AuthUser actor = SecurityUtils.currentUser();
        List<DocumentImportTask> tasks = importService.getTasksBySubjectForActor(
                subjectId, actor.id(), isReviewerOrAdmin(actor));
        return Result.ok(tasks.stream().map(task -> toVO(task, actor)).toList());
    }

    /**
     * 发布任务（将AI抽取结果发布为正式题目或学习资源）
     */
    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAnyRole('REVIEWER','ADMIN')")
    public Result<Void> publishTask(@PathVariable Long id) {
        AuthUser actor = SecurityUtils.currentUser();
        publishImportService.publishTask(id, actor.id(), true);
        return Result.ok(null);
    }

    private ImportTaskVO toVO(DocumentImportTask task, AuthUser actor) {
        DocumentImportService.TaskCapabilities capabilities = importService.capabilities(task, actor);
        return new ImportTaskVO(
                task.getId(),
                task.getOwnerUserId(),
                task.getReviewerUserId(),
                task.getStoredFileId(),
                task.getFileName(),
                task.getFileType(),
                task.getImportType(),
                task.getSubjectId(),
                task.getCategoryId(),
                task.getStatus(),
                task.getErrorMessage(),
                task.getAiResult(),
                task.getVersion(),
                capabilities.canEdit(),
                capabilities.canPublish(),
                capabilities.legacyFrozen(),
                task.getPublishedAt(),
                task.getCreatedAt(),
                task.getUpdatedAt(),
                task.getSubjectApplicationId(),
                task.getSubjectId() == null && task.getSubjectApplicationId() == null ? null : targets.subjectName(task),
                task.getSubjectApplicationId() == null ? null : targets.application(task).getStatus().name(),
                task.getRequestedCategoryName(),
                task.getReviewReason(),
                task.getStatus() == com.example.learning.document.entity.TaskStatus.REJECTED && actor.id().equals(task.getOwnerUserId())
        );
    }

    @PatchMapping("/{id}/preview")
    public Result<ImportTaskVO> updateTaskPreview(@PathVariable Long id,
                                                  @Valid @RequestBody UpdateImportPreviewRequest request) {
        AuthUser actor = SecurityUtils.currentUser();
        DocumentImportTask task = importService.updatePreview(
                id, actor.id(), isReviewerOrAdmin(actor), request.version(), request.aiResult());
        return Result.ok(toVO(task, actor));
    }

    private DocumentImportTask requireTaskAccess(Long taskId) {
        AuthUser actor = SecurityUtils.currentUser();
        return importService.getTaskForActor(taskId, actor.id(), isReviewerOrAdmin(actor));
    }

    private boolean isReviewerOrAdmin(AuthUser actor) {
        return "ROLE_ADMIN".equals(actor.role()) || "ROLE_REVIEWER".equals(actor.role());
    }

}
