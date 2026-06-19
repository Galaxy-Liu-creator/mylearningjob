package com.example.learning.question.service;

import com.example.learning.question.dto.QuestionDetailVO;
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
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuestionServiceSetTest {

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

    private Question q(long id, QuestionType type) {
        Question q = new Question();
        q.setId(id);
        q.setCategoryId(10L);
        q.setType(type);
        q.setContent("题干" + id);
        q.setDifficulty(3);
        q.setAnswer("A");
        q.setAnalysis("解析");
        return q;
    }

    @Test
    void detailsBySourceFileUrl_practiceMode_hidesAnswer() {
        when(questionRepository.findByStatusAndSourceFileUrlOrderByIdAsc(1, "/upload/x.pdf"))
                .thenReturn(List.of(q(1L, QuestionType.JUDGE)));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(List.of(1L))).thenReturn(List.of());
        when(favoriteQuery.favoriteQuestionIds(99L, List.of(1L))).thenReturn(Set.of());
        when(categoryRepository.findAllById(Set.of(10L))).thenReturn(List.of());

        List<QuestionDetailVO> result = service().detailsBySourceFileUrl(99L, "/upload/x.pdf", false);

        assertEquals(1, result.size());
        assertNull(result.get(0).answer());
        assertNull(result.get(0).analysis());
    }

    @Test
    void detailsBySourceFileUrl_viewMode_showsAnswer() {
        when(questionRepository.findByStatusAndSourceFileUrlOrderByIdAsc(1, "/upload/x.pdf"))
                .thenReturn(List.of(q(1L, QuestionType.JUDGE)));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(List.of(1L))).thenReturn(List.of());
        when(favoriteQuery.favoriteQuestionIds(99L, List.of(1L))).thenReturn(Set.of());
        when(categoryRepository.findAllById(Set.of(10L))).thenReturn(List.of());

        List<QuestionDetailVO> result = service().detailsBySourceFileUrl(99L, "/upload/x.pdf", true);

        assertEquals("A", result.get(0).answer());
        assertEquals("解析", result.get(0).analysis());
    }

    @Test
    void detailsBySourceFileUrl_blank_returnsEmpty() {
        assertTrue(service().detailsBySourceFileUrl(99L, "  ", true).isEmpty());
        verifyNoInteractions(questionRepository);
    }
}
