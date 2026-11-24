package com.example.learning.questionset.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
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
import static org.mockito.ArgumentMatchers.anyLong;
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

    private DocumentImportTask task(long id, long storedFileId) {
        DocumentImportTask t = new DocumentImportTask();
        t.setId(id);
        t.setFileName("第1章.pdf");
        t.setStoredFileId(storedFileId);
        t.setImportType(ImportType.QUESTION_BANK);
        t.setStatus(TaskStatus.PUBLISHED);
        t.setSubjectId(5L);
        return t;
    }

    @Test
    void listBySubject_filtersEmptySets() {
        DocumentImportTask t1 = task(1L, 501L);
        DocumentImportTask t2 = task(2L, 502L);
        when(taskRepository.findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
                5L, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED)).thenReturn(List.of(t1, t2));
        when(questionRepository.countByStatusAndSourceStoredFileId(1, 501L)).thenReturn(8L);
        when(questionRepository.countByStatusAndSourceStoredFileId(1, 502L)).thenReturn(0L);

        List<QuestionSetVO> sets = service().listBySubject(5L);

        assertEquals(1, sets.size());
        assertEquals(1L, sets.get(0).taskId());
        assertEquals(8L, sets.get(0).questionCount());
    }

    @Test
    void setQuestions_rejectsNonPublished() {
        DocumentImportTask t = task(1L, 501L);
        t.setStatus(TaskStatus.REVIEWING);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        assertThrows(BusinessException.class, () -> service().setQuestions(1L, "practice", 99L));
    }

    @Test
    void setQuestions_viewModeDelegatesWithAnswers() {
        DocumentImportTask t = task(1L, 501L);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));
        when(questionService.detailsBySourceStoredFileId(99L, 501L, true)).thenReturn(List.of());

        service().setQuestions(1L, "view", 99L);

        verify(questionService).detailsBySourceStoredFileId(99L, 501L, true);
    }

    @Test
    void questionTypeCounts_returnsAllTypesIncludingEmptyTypes() {
        DocumentImportTask t = task(1L, 501L);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));
        when(questionRepository.countGroupByTypeAndStatusAndSourceStoredFileId(1, 501L))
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
        DocumentImportTask t = task(1L, 501L);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));
        when(questionService.randomBySourceStoredFileId(99L, 501L, "SINGLE", 5)).thenReturn(List.of());

        service().randomSetQuestions(1L, "SINGLE", 5, 99L);

        verify(questionService).randomBySourceStoredFileId(99L, 501L, "SINGLE", 5);
    }

    @Test
    void renameSet_updatesFileName() {
        DocumentImportTask t = task(1L, 501L);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().renameSet(1L, " 期末模拟卷 ");

        assertEquals("期末模拟卷", t.getFileName());
        verify(taskRepository).save(t);
    }

    @Test
    void renameSet_blankName_throws() {
        DocumentImportTask t = task(1L, 501L);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        assertThrows(BusinessException.class, () -> service().renameSet(1L, "  "));
    }

    @Test
    void archivedSetRejectsRenameAndDeleteWithStableConflictCode() {
        DocumentImportTask t = task(1L, 501L);
        t.setStatus(TaskStatus.ARCHIVED);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        BusinessException rename = assertThrows(BusinessException.class,
                () -> service().renameSet(1L, "new name"));
        BusinessException delete = assertThrows(BusinessException.class,
                () -> service().deleteSet(1L, true));

        assertEquals(ErrorCode.IMPORT_TASK_ARCHIVED, rename.getErrorCode());
        assertEquals(ErrorCode.IMPORT_TASK_ARCHIVED, delete.getErrorCode());
        verifyNoInteractions(questionRepository);
        verify(taskRepository, never()).delete(any(com.example.learning.document.entity.DocumentImportTask.class));
    }

    @Test
    void deleteSet_default_unlinksQuestionsAndDeletesTask() {
        DocumentImportTask t = task(1L, 501L);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().deleteSet(1L, false);

        verify(questionRepository).clearSourceStoredFile(501L);
        verify(questionRepository, never()).softDeleteBySourceStoredFileId(anyLong());
        verify(taskRepository).delete(t);
    }

    @Test
    void deleteSet_withQuestions_softDeletesQuestions() {
        DocumentImportTask t = task(1L, 501L);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().deleteSet(1L, true);

        verify(questionRepository).softDeleteBySourceStoredFileId(501L);
        verify(questionRepository, never()).clearSourceStoredFile(anyLong());
        verify(taskRepository).delete(t);
    }

    @Test
    void deleteSet_cleansUpDocumentChunks() {
        DocumentChunkRepository chunkRepository = mock(DocumentChunkRepository.class);
        QuestionSetService fullService = new QuestionSetService(
                taskRepository, questionRepository, questionService, subjectRepository, chunkRepository);
        DocumentImportTask t = task(1L, 501L);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        fullService.deleteSet(1L, true);

        verify(chunkRepository).deleteByTaskId(1L);
        verify(taskRepository).delete(t);
    }

    @Test
    void listBySubject_sortsSetsByChapterAscending() {
        DocumentImportTask ch3 = task(3L, 503L);
        ch3.setFileName("第三章 进程同步习题.pdf");
        DocumentImportTask ch10 = task(10L, 510L);
        ch10.setFileName("第十章 I/O管理习题.pdf");
        DocumentImportTask ch1 = task(1L, 501L);
        ch1.setFileName("第一章 操作系统概述习题.pdf");
        DocumentImportTask ch2 = task(2L, 502L);
        ch2.setFileName("第二章 进程管理习题.pdf");

        when(taskRepository.findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
                5L, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED)).thenReturn(List.of(ch3, ch10, ch1, ch2));
        when(questionRepository.countByStatusAndSourceStoredFileId(eq(1), anyLong())).thenReturn(5L);

        List<QuestionSetVO> sets = service().listBySubject(5L);

        assertEquals(List.of(1L, 2L, 3L, 10L), sets.stream().map(QuestionSetVO::taskId).toList());
    }
}
