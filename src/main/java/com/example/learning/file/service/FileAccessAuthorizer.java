package com.example.learning.file.service;

import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 私有文件的最小授权模型：owner、管理员及导入任务审核人。 */
@Component
@RequiredArgsConstructor
public class FileAccessAuthorizer {

    private final DocumentImportTaskRepository documentImportTaskRepository;

    public boolean canRead(StoredFile file, AuthUser actor) {
        if (actor == null) {
            return false;
        }
        if (isAdmin(actor) || file.getOwnerUserId().equals(actor.id())) {
            return true;
        }
        return documentImportTaskRepository.findFirstByStoredFileId(file.getId())
                .map(task -> canReadTaskSource(task, actor))
                .orElse(false);
    }

    private boolean canReadTaskSource(DocumentImportTask task, AuthUser actor) {
        return task.getOwnerUserId().equals(actor.id()) || isReviewer(actor);
    }

    private boolean isAdmin(AuthUser actor) {
        return "ROLE_ADMIN".equals(actor.role());
    }

    private boolean isReviewer(AuthUser actor) {
        return "ROLE_REVIEWER".equals(actor.role()) || isAdmin(actor);
    }
}
