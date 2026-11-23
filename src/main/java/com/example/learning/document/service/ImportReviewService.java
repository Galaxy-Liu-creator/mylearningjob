package com.example.learning.document.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.*;
import com.example.learning.document.dto.*;
import com.example.learning.document.entity.*;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.document.upload.ImportUploadRepository;
import com.example.learning.document.upload.ImportUploadService;
import com.example.learning.security.AuthUser;
import com.example.learning.subject.entity.SubjectApplication;
import com.example.learning.subject.service.SubjectCatalogService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service @RequiredArgsConstructor
public class ImportReviewService {
    private final DocumentImportTaskRepository tasks;
    private final ImportUploadRepository uploads;
    private final SubjectCatalogService catalog;
    private final ImportTargetService targets;
    private final ImportTaskAuditService audit;
    private final PublishImportService publisher;
    private final ImportUploadService uploadService;

    @Transactional(readOnly = true)
    public PageResult<ImportReviewVO> list(AuthUser actor, int page, int size, TaskStatus status, ImportType type, String keyword) {
        SubjectCatalogService.requireAdmin(actor);
        Specification<DocumentImportTask> filter = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.isNotNull(root.get("storedFileId")));
            if (status != null) where.add(cb.equal(root.get("status"), status));
            if (type != null) where.add(cb.equal(root.get("importType"), type));
            if (keyword != null && !keyword.isBlank()) {
                String escaped = keyword.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                where.add(cb.like(cb.lower(root.get("fileName")), "%" + escaped + "%", '\\'));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
        var result = tasks.findAll(filter, PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        return PageResult.of(result.getContent().stream().map(this::view).toList(), result.getTotalElements(), page, size);
    }

    @Transactional
    public ImportReviewVO approve(Long id, ReviewImportRequest request, AuthUser actor) {
        SubjectCatalogService.requireAdmin(actor);
        DocumentImportTask task = locked(id);
        if (task.getStatus() == TaskStatus.PUBLISHED) {
            if (request.subjectId() != null && !request.subjectId().equals(task.getSubjectId()))
                throw new BusinessException(ErrorCode.CONFLICT, "任务已发布到另一学科");
            return view(task);
        }
        checkVersion(task, request.version());
        requireReviewing(task);
        if (task.getSubjectApplicationId() != null)
            task.setSubjectId(catalog.approve(task.getSubjectApplicationId(), request.subjectId(), actor));
        else if (request.subjectId() != null) task.setSubjectId(catalog.enabled(request.subjectId()).getId());
        if (task.getSubjectId() == null) throw new BusinessException(ErrorCode.PARAM_ERROR, "缺少学科归属");
        task.setReviewReason(null);
        tasks.saveAndFlush(task);
        publisher.publishTask(id, actor.id(), true);
        syncUpload(task);
        tasks.flush();
        return view(task);
    }

    @Transactional
    public ImportReviewVO reject(Long id, RejectImportRequest request, AuthUser actor) {
        SubjectCatalogService.requireAdmin(actor);
        String reason = request.reason() == null ? "" : request.reason().strip();
        if (reason.isEmpty() || reason.length() > 500) throw new BusinessException(ErrorCode.PARAM_ERROR, "驳回原因须为 1–500 个字符");
        DocumentImportTask task = locked(id);
        if (task.getStatus() == TaskStatus.REJECTED && reason.equals(task.getReviewReason())) return view(task);
        checkVersion(task, request.version()); requireReviewing(task);
        if (task.getSubjectApplicationId() != null
                && targets.application(task).getStatus() == SubjectApplication.Status.PENDING)
            catalog.reject(task.getSubjectApplicationId(), reason, actor);
        task.setStatus(TaskStatus.REJECTED); task.setReviewReason(reason); task.setReviewerUserId(actor.id());
        tasks.saveAndFlush(task);
        audit.record(id, actor.id(), "REJECT", "REVIEWING", reason, null);
        return view(task);
    }

    @Transactional
    public ImportReviewVO resubmit(Long id, ResubmitImportRequest request, AuthUser actor) {
        DocumentImportTask task = locked(id);
        if (!actor.id().equals(task.getOwnerUserId())) throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        checkVersion(task, request.version());
        if (task.getStatus() != TaskStatus.REJECTED) throw new BusinessException(ErrorCode.CONFLICT, "仅已驳回任务可以重新提交");
        ImportUploadService.validateTarget(request.subjectId(), request.newSubjectName(), request.categoryId(), request.newCategoryName());
        Long subjectId = request.subjectId();
        task.setSubjectApplicationId(null);
        if (subjectId == null) {
            if ("ROLE_ADMIN".equals(actor.role())) subjectId = catalog.create(
                    new com.example.learning.subject.dto.CreateSubjectRequest(request.newSubjectName(), null, null), actor).getId();
            else task.setSubjectApplicationId(catalog.apply(request.newSubjectName(), actor.id()).getId());
        } else catalog.enabled(subjectId);
        uploadService.validateCategory(subjectId, request.categoryId());
        task.setSubjectId(subjectId); task.setCategoryId(request.categoryId());
        task.setRequestedCategoryName(ImportUploadService.trim(request.newCategoryName()));
        task.setStatus(TaskStatus.REVIEWING); task.setReviewReason(null); task.setReviewerUserId(null);
        tasks.saveAndFlush(task); syncUpload(task);
        audit.record(id, actor.id(), "RESUBMIT", "REJECTED", "REVIEWING", null);
        return view(task);
    }

    private DocumentImportTask locked(Long id) {
        DocumentImportTask task = tasks.findByIdForUpdate(id).orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));
        if (task.getStatus() == TaskStatus.ARCHIVED) throw new BusinessException(ErrorCode.IMPORT_TASK_ARCHIVED);
        if (task.getStoredFileId() == null) throw new BusinessException(ErrorCode.INVALID_OPERATION, "历史导入任务已冻结");
        return task;
    }

    private void checkVersion(DocumentImportTask task, Long version) {
        if (version == null || !version.equals(task.getVersion())) throw new BusinessException(ErrorCode.CONFLICT, "任务已变化，请刷新后重试");
    }

    private void requireReviewing(DocumentImportTask task) {
        if (task.getStatus() != TaskStatus.REVIEWING) throw new BusinessException(ErrorCode.CONFLICT, "仅待审核任务可以审核");
    }

    private void syncUpload(DocumentImportTask task) {
        uploads.findByTaskId(task.getId()).ifPresent(upload -> {
            upload.setSubjectId(task.getSubjectId()); upload.setSubjectApplicationId(task.getSubjectApplicationId());
            upload.setCategoryId(task.getCategoryId()); upload.setRequestedCategoryName(task.getRequestedCategoryName());
            if (task.getSubjectApplicationId() != null) upload.setRequestedSubjectName(targets.application(task).getName());
            uploads.save(upload);
        });
    }

    private ImportReviewVO view(DocumentImportTask task) {
        return new ImportReviewVO(task.getId(), task.getOwnerUserId(), task.getFileName(), task.getImportType(),
                task.getSubjectId(), task.getSubjectId() == null && task.getSubjectApplicationId() == null ? null : targets.subjectName(task),
                task.getSubjectApplicationId(), task.getSubjectApplicationId() == null ? null : targets.application(task).getStatus().name(),
                task.getCategoryId(), task.getRequestedCategoryName(), task.getStatus(), task.getReviewReason(), task.getVersion(), task.getCreatedAt());
    }
}
