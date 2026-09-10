package com.example.learning.admin.service;

import com.example.learning.admin.dto.QuestionUpsertDTO;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminQuestionServiceSetTest {

    @Mock QuestionRepository questionRepository;
    @Mock QuestionOptionRepository optionRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock DocumentImportTaskRepository taskRepository;
    @Mock SubjectRepository subjectRepository;

    AdminQuestionService service() {
        return new AdminQuestionService(questionRepository, optionRepository, categoryRepository,
                taskRepository, subjectRepository);
    }

    private QuestionUpsertDTO judgeDto(Long setId) {
        return new QuestionUpsertDTO(10L, QuestionType.JUDGE, "题干", null, "T",
                null, null, 3, 1, setId);
    }

    @Test
    void create_withSetId_setsStoredFileSourceAndAlignsCategory() {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(7L);
        task.setStoredFileId(88L);
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.PUBLISHED);
        task.setSubjectId(5L);
        Subject subject = new Subject();
        subject.setId(5L);
        subject.setName("数学");
        Category root = new Category();
        root.setId(100L);
        root.setName("数学");
        root.setParentId(null);

        when(categoryRepository.findById(10L)).thenReturn(Optional.of(new Category()));
        when(taskRepository.findById(7L)).thenReturn(Optional.of(task));
        when(subjectRepository.findById(5L)).thenReturn(Optional.of(subject));
        when(categoryRepository.findFirstByNameAndParentIdIsNull("数学")).thenReturn(Optional.of(root));

        service().create(judgeDto(7L));

        ArgumentCaptor<Question> captor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(captor.capture());
        assertEquals("stored-file:88", captor.getValue().getSourceFileUrl());
        assertEquals(88L, captor.getValue().getSourceStoredFileId());
        assertEquals(100L, captor.getValue().getCategoryId());
    }

    @Test
    void create_withUnpublishedSet_throws() {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(7L);
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.REVIEWING);
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(new Category()));
        when(taskRepository.findById(7L)).thenReturn(Optional.of(task));

        assertThrows(BusinessException.class, () -> service().create(judgeDto(7L)));
    }

    @Test
    void create_withArchivedSet_returnsStableArchivedConflict() {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(7L);
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.ARCHIVED);
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(new Category()));
        when(taskRepository.findById(7L)).thenReturn(Optional.of(task));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service().create(judgeDto(7L)));

        assertEquals(com.example.learning.common.result.ErrorCode.IMPORT_TASK_ARCHIVED,
                exception.getErrorCode());
    }
}
