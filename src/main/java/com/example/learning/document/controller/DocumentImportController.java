package com.example.learning.document.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.Result;
import com.example.learning.document.dto.CreateImportTaskRequest;
import com.example.learning.document.dto.ImportTaskVO;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.service.DocumentImportService;
import com.example.learning.document.service.PublishImportService;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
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

    @Value("${app.upload.dir}")
    private String uploadDir;

    /**
     * 创建导入任务
     */
    @PostMapping
    public Result<ImportTaskVO> createTask(@Valid @RequestBody CreateImportTaskRequest request) {
        DocumentImportTask task = importService.createTask(
                request.fileName(),
                request.fileUrl(),
                request.importType(),
                request.subjectId(),
                request.categoryId()
        );
        return Result.ok(toVO(task));
    }

    /**
     * 解析文档
     */
    @PostMapping("/{id}/parse")
    public Result<ImportTaskVO> parseDocument(@PathVariable Long id) {
        importService.parseDocument(id, uploadDir);
        DocumentImportTask task = importService.getTask(id);
        return Result.ok(toVO(task));
    }

    /**
     * AI抽取：校验并置为 AI_EXTRACTING 后立即返回，抽取在后台线程执行，
     * 前端轮询 GET /{id}/preview 直到 REVIEWING / FAILED。
     */
    @PostMapping("/{id}/ai-extract")
    public Result<ImportTaskVO> aiExtract(@PathVariable Long id) {
        DocumentImportTask task = importService.getTask(id);
        Subject subject = subjectRepository.findById(task.getSubjectId())
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));

        importService.prepareAiExtract(id);
        importService.aiExtractAsync(id, subject.getName());
        return Result.ok(toVO(importService.getTask(id)));
    }

    /**
     * 查询任务详情（包含预览数据）
     */
    @GetMapping("/{id}/preview")
    public Result<ImportTaskVO> getTaskPreview(@PathVariable Long id) {
        DocumentImportTask task = importService.getTask(id);
        return Result.ok(toVO(task));
    }

    /**
     * 查询学科下的所有任务
     */
    @GetMapping
    public Result<List<ImportTaskVO>> getTasksBySubject(@RequestParam Long subjectId) {
        List<DocumentImportTask> tasks = importService.getTasksBySubject(subjectId);
        return Result.ok(tasks.stream().map(this::toVO).toList());
    }

    /**
     * 发布任务（将AI抽取结果发布为正式题目或学习资源）
     */
    @PostMapping("/{id}/publish")
    public Result<Void> publishTask(@PathVariable Long id) {
        publishImportService.publishTask(id);
        return Result.ok(null);
    }

    private ImportTaskVO toVO(DocumentImportTask task) {
        return new ImportTaskVO(
                task.getId(),
                task.getFileName(),
                task.getFileUrl(),
                task.getFileType(),
                task.getImportType(),
                task.getSubjectId(),
                task.getCategoryId(),
                task.getStatus(),
                task.getErrorMessage(),
                task.getAiResult(),
                task.getCreatedAt(),
                task.getUpdatedAt()
        );
    }
}
