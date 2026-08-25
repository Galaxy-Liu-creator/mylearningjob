package com.example.learning.questionset.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.QuestionService;
import com.example.learning.questionset.dto.QuestionSetVO;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuestionSetServiceTest {

    @Mock DocumentImportTaskRepository taskRepository;
    @Mock QuestionRepository questionRepository;
    @Mock QuestionService questionService;
    @Mock SubjectRepository subjectRepository;

    QuestionSetService service() {
        return new QuestionSetService(taskRepository, questionRepository, questionService, subjectRepository);
    }

    private DocumentImportTask task(long id, String fileUrl) {
        DocumentImportTask t = new DocumentImportTask();
        t.setId(id);
        t.setFileName("第1章.pdf");
        t.setFileUrl(fileUrl);
        t.setImportType(ImportType.QUESTION_BANK);
        t.setStatus(TaskStatus.PUBLISHED);
        t.setSubjectId(5L);
        return t;
    }

    @Test
    void listBySubject_filtersEmptySets() {
        DocumentImportTask t1 = task(1L, "/upload/a.pdf");
        DocumentImportTask t2 = task(2L, "/upload/b.pdf");
        when(taskRepository.findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
                5L, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED)).thenReturn(List.of(t1, t2));
        when(questionRepository.countByStatusAndSourceFileUrl(1, "/upload/a.pdf")).thenReturn(8L);
        when(questionRepository.countByStatusAndSourceFileUrl(1, "/upload/b.pdf")).thenReturn(0L);

        List<QuestionSetVO> sets = service().listBySubject(5L);

        assertEquals(1, sets.size());
        assertEquals(1L, sets.get(0).taskId());
        assertEquals(8L, sets.get(0).questionCount());
    }

    @Test
    void setQuestions_rejectsNonPublished() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        t.setStatus(TaskStatus.REVIEWING);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        assertThrows(BusinessException.class, () -> service().setQuestions(1L, "practice", 99L));
    }

    @Test
    void setQuestions_viewModeDelegatesWithAnswers() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));
        when(questionService.detailsBySourceFileUrl(99L, "/upload/a.pdf", true)).thenReturn(List.of());

        service().setQuestions(1L, "view", 99L);

        verify(questionService).detailsBySourceFileUrl(99L, "/upload/a.pdf", true);
    }

    @Test
    void questionTypeCounts_returnsAllTypesIncludingEmptyTypes() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));
        when(questionRepository.countGroupByTypeAndStatusAndSourceFileUrl(1, "/upload/a.pdf"))
                .thenReturn(List.of(
                        new Object[]{QuestionType.SINGLE, 3L},
                        new Object[]{QuestionType.ESSAY, 1L}));

        var counts = service().questionTypeCounts(1L);

        assertEquals(4, counts.size());
        assertEquals(3L, counts.get(0).count());
        assertEquals(0L, counts.get(1).count());
        assertEquals(0L, counts.get(2).count());
        assertEquals(1L, counts.get(3).count());
    }

    @Test
    void randomSetQuestions_delegatesOnlyAfterPublishedSetValidation() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));
        when(questionService.randomBySourceFileUrl(99L, "/upload/a.pdf", "SINGLE", 5)).thenReturn(List.of());

        service().randomSetQuestions(1L, "SINGLE", 5, 99L);

        verify(questionService).randomBySourceFileUrl(99L, "/upload/a.pdf", "SINGLE", 5);
    }

    @Test
    void renameSet_updatesFileName() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().renameSet(1L, " 期末模拟卷 ");

        assertEquals("期末模拟卷", t.getFileName());
        verify(taskRepository).save(t);
    }

    @Test
    void renameSet_blankName_throws() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        assertThrows(BusinessException.class, () -> service().renameSet(1L, "  "));
    }

    @Test
    void deleteSet_default_unlinksQuestionsAndDeletesTask() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().deleteSet(1L, false);

        verify(questionRepository).clearSourceFileUrl("/upload/a.pdf");
        verify(questionRepository, never()).softDeleteBySourceFileUrl(anyString());
        verify(taskRepository).delete(t);
    }

    @Test
    void deleteSet_withQuestions_softDeletesQuestions() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().deleteSet(1L, true);

        verify(questionRepository).softDeleteBySourceFileUrl("/upload/a.pdf");
        verify(questionRepository, never()).clearSourceFileUrl(anyString());
        verify(taskRepository).delete(t);
    }
}
