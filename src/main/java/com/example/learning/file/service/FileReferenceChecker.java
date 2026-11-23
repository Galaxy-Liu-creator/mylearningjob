package com.example.learning.file.service;

import com.example.learning.document.repository.DocumentImportAssetRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.resource.repository.LearningResourceAssetRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 集中检查文件是否仍被业务实体引用，避免清理器误删可用文件。 */
@Component
@RequiredArgsConstructor
public class FileReferenceChecker {

    private final DocumentImportTaskRepository documentImportTaskRepository;
    private final DocumentImportAssetRepository documentImportAssetRepository;
    private final LearningResourceRepository learningResourceRepository;
    private final LearningResourceAssetRepository learningResourceAssetRepository;
    private final QuestionRepository questionRepository;

    public ReferenceState referenceState(Long storedFileId) {
        if (documentImportTaskRepository.existsByStoredFileId(storedFileId)
                || documentImportAssetRepository.existsByStoredFileId(storedFileId)) {
            return ReferenceState.DOCUMENT_IMPORT_TASK;
        }
        if (learningResourceRepository.existsByStoredFileId(storedFileId)
                || learningResourceAssetRepository.existsByStoredFileId(storedFileId)) {
            return ReferenceState.LEARNING_RESOURCE;
        }
        if (questionRepository.existsBySourceStoredFileId(storedFileId)) {
            return ReferenceState.QUESTION;
        }
        return ReferenceState.NONE;
    }

    public enum ReferenceState {
        NONE, DOCUMENT_IMPORT_TASK, LEARNING_RESOURCE, QUESTION
    }
}
