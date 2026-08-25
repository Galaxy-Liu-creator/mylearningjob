package com.example.learning.question.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.AnswerRecordRepository;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.grading.GradingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuestionServiceRandomTest {

    @Mock QuestionRepository questionRepository;
    @Mock QuestionOptionRepository optionRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock AnswerRecordRepository answerRecordRepository;
    @Mock GradingService gradingService;
    @Mock FavoriteQuery favoriteQuery;
    @Mock ApplicationEventPublisher eventPublisher;

    QuestionService service() {
        return new QuestionService(questionRepository, optionRepository, categoryRepository,
                answerRecordRepository, gradingService, favoriteQuery, eventPublisher);
    }

    @Test
    void randomByCategories_emptyCategories_returnsEmpty() {
        when(questionRepository.findIdsByTypesAndCategories(anySet(), eq(Set.of())))
                .thenReturn(List.of());
        assertTrue(service().randomByCategories(99L, Set.of(), null, 10).isEmpty());
    }

    @Test
    void randomByCategories_returnsQuestions() {
        Question q = new Question();
        q.setId(1L); q.setCategoryId(10L); q.setType(QuestionType.SINGLE);
        q.setContent("t"); q.setDifficulty(2); q.setAnswer("A");
        when(questionRepository.findIdsByTypesAndCategories(anySet(), eq(Set.of(10L))))
                .thenReturn(List.of(1L));
        when(questionRepository.findAllById(List.of(1L))).thenReturn(List.of(q));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(List.of(1L))).thenReturn(List.of());
        when(favoriteQuery.favoriteQuestionIds(eq(99L), anyList())).thenReturn(Set.of());
        when(categoryRepository.findAllById(anySet())).thenReturn(List.of());

        assertEquals(1, service().randomByCategories(99L, Set.of(10L), null, 0).size());
    }

    @Test
    void randomBySourceFileUrl_keepsEverySelectedTypeAndHidesAnswers() {
        Question single = question(1L, QuestionType.SINGLE, "A");
        Question multiple = question(2L, QuestionType.MULTIPLE, "A,C");
        Question judge = question(3L, QuestionType.JUDGE, "T");
        when(questionRepository.findByStatusAndSourceFileUrlOrderByIdAsc(1, "/sets/mock.pdf"))
                .thenReturn(List.of(single, multiple, judge));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(anyList())).thenReturn(List.of());
        when(favoriteQuery.favoriteQuestionIds(eq(99L), anyList())).thenReturn(Set.of());
        when(categoryRepository.findAllById(anySet())).thenReturn(List.of());

        var questions = service().randomBySourceFileUrl(99L, "/sets/mock.pdf", "SINGLE,MULTIPLE", 2);

        assertEquals(2, questions.size());
        assertTrue(questions.stream().anyMatch(item -> item.type() == QuestionType.SINGLE));
        assertTrue(questions.stream().anyMatch(item -> item.type() == QuestionType.MULTIPLE));
        assertTrue(questions.stream().allMatch(item -> item.answer() == null
                && item.referenceAnswer() == null && item.analysis() == null));
    }

    @Test
    void randomBySourceFileUrl_rejectsCountBelowSelectedTypeCount() {
        when(questionRepository.findByStatusAndSourceFileUrlOrderByIdAsc(1, "/sets/mock.pdf"))
                .thenReturn(List.of(
                        question(1L, QuestionType.SINGLE, "A"),
                        question(2L, QuestionType.MULTIPLE, "A,C")));

        assertThrows(BusinessException.class,
                () -> service().randomBySourceFileUrl(99L, "/sets/mock.pdf", "SINGLE,MULTIPLE", 1));
    }

    private Question question(Long id, QuestionType type, String answer) {
        Question q = new Question();
        q.setId(id);
        q.setCategoryId(10L);
        q.setType(type);
        q.setContent("题目 " + id);
        q.setDifficulty(2);
        q.setAnswer(answer);
        return q;
    }
}
