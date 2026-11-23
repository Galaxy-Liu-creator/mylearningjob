package com.example.learning.file.service;

import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.repository.DocumentImportAssetRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceAssetRepository;
import com.example.learning.security.AuthUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 私有文件的最小授权模型：
 * - 文件 owner / 管理员可读；
 * - 导入任务原件及预览期派生配图：任务 owner / 审核员 / 管理员可读；
 * - 已发布学习资源关联配图：任意已登录用户可读（未发布草稿及匿名请求保持拒绝）。
 */
@Component
public class FileAccessAuthorizer {

    private final DocumentImportTaskRepository documentImportTaskRepository;
    private final DocumentImportAssetRepository documentImportAssetRepository;
    private final LearningResourceAssetRepository learningResourceAssetRepository;

    @Autowired
    public FileAccessAuthorizer(DocumentImportTaskRepository documentImportTaskRepository,
                                DocumentImportAssetRepository documentImportAssetRepository,
                                LearningResourceAssetRepository learningResourceAssetRepository) {
        this.documentImportTaskRepository = documentImportTaskRepository;
        this.documentImportAssetRepository = documentImportAssetRepository;
        this.learningResourceAssetRepository = learningResourceAssetRepository;
    }

    public FileAccessAuthorizer(DocumentImportTaskRepository documentImportTaskRepository) {
        this(documentImportTaskRepository, null, null);
    }

    public boolean canRead(StoredFile file, AuthUser actor) {
        if (actor == null) {
            return false;
        }
        if (isAdmin(actor) || file.getOwnerUserId().equals(actor.id())) {
            return true;
        }
        if (documentImportTaskRepository.findFirstByStoredFileId(file.getId())
                .map(task -> canReadTaskSource(task, actor))
                .orElse(false)) {
            return true;
        }
        if (learningResourceAssetRepository != null
                && file.getPurpose() == StoredFile.Purpose.IMAGE
                && learningResourceAssetRepository.existsByStoredFileIdAndResourceStatus(
                        file.getId(), ResourceStatus.PUBLISHED)) {
            return true;
        }
        if (documentImportAssetRepository != null) {
            return documentImportAssetRepository.findFirstByStoredFileId(file.getId())
                    .flatMap(asset -> documentImportTaskRepository.findById(asset.getTaskId()))
                    .map(task -> canReadTaskSource(task, actor))
                    .orElse(false);
        }
        return false;
    }

    private boolean canReadTaskSource(DocumentImportTask task, AuthUser actor) {
        return (task.getOwnerUserId() != null && task.getOwnerUserId().equals(actor.id())) || isReviewer(actor);
    }

    private boolean isAdmin(AuthUser actor) {
        return "ROLE_ADMIN".equals(actor.role());
    }

    private boolean isReviewer(AuthUser actor) {
        return "ROLE_REVIEWER".equals(actor.role());
    }
}
