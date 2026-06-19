package com.example.learning.question.service;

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
}
