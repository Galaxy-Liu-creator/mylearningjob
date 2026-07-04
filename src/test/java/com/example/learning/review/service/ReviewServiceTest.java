package com.example.learning.review.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.service.QuestionService;
import com.example.learning.review.dto.DueCountVO;
import com.example.learning.review.dto.ReviewCardVO;
import com.example.learning.review.entity.ReviewCard;
import com.example.learning.review.repository.ReviewCardRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ReviewService 纯 Mockito 单元测试：建卡/重置、评分调度、今日队列、到期分布。
 */
@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long QUESTION_ID = 100L;
    private static final Long CARD_ID = 10L;

    @Mock
    private ReviewCardRepository reviewCardRepository;

    @Mock
    private QuestionService questionService;

    private ReviewService reviewService;

    @BeforeEach
    void setUp() {
        reviewService = new ReviewService(reviewCardRepository, questionService);
    }

    private ReviewCard card(Long id, double ef, int intervalDays, int repetition, LocalDate dueDate) {
        ReviewCard card = new ReviewCard();
        card.setId(id);
        card.setUserId(USER_ID);
        card.setQuestionId(QUESTION_ID);
        card.setEaseFactor(BigDecimal.valueOf(ef));
        card.setIntervalDays(intervalDays);
        card.setRepetition(repetition);
        card.setDueDate(dueDate);
        return card;
    }

    private QuestionDetailVO detail(Long questionId) {
        return new QuestionDetailVO(questionId, 1L, "分类", QuestionType.SINGLE,
                "题干", List.of(), 3, false, null, null, null);
    }

    // ===== ensureCard =====

    @Test
    void ensureCard_notExists_createsNewCardDueToday() {
        when(reviewCardRepository.findByUserIdAndQuestionId(USER_ID, QUESTION_ID))
                .thenReturn(Optional.empty());

        reviewService.ensureCard(USER_ID, QUESTION_ID);

        ArgumentCaptor<ReviewCard> captor = ArgumentCaptor.forClass(ReviewCard.class);
        verify(reviewCardRepository).save(captor.capture());
        ReviewCard saved = captor.getValue();
        assertEquals(USER_ID, saved.getUserId());
        assertEquals(QUESTION_ID, saved.getQuestionId());
        assertEquals(0, BigDecimal.valueOf(2.5).compareTo(saved.getEaseFactor()));
        assertEquals(0, saved.getIntervalDays());
        assertEquals(0, saved.getRepetition());
        assertEquals(LocalDate.now(), saved.getDueDate());
    }

    @Test
    void ensureCard_exists_resetsRepetitionAndDueTomorrow() {
        ReviewCard existing = card(CARD_ID, 2.8, 15, 4, LocalDate.now().plusDays(10));
        when(reviewCardRepository.findByUserIdAndQuestionId(USER_ID, QUESTION_ID))
                .thenReturn(Optional.of(existing));

        reviewService.ensureCard(USER_ID, QUESTION_ID);

        ArgumentCaptor<ReviewCard> captor = ArgumentCaptor.forClass(ReviewCard.class);
        verify(reviewCardRepository).save(captor.capture());
        ReviewCard saved = captor.getValue();
        assertEquals(CARD_ID, saved.getId());
        assertEquals(0, saved.getRepetition());
        assertEquals(1, saved.getIntervalDays());
        assertEquals(LocalDate.now().plusDays(1), saved.getDueDate());
        // EF 保留原值，不因重置而变化
        assertEquals(0, BigDecimal.valueOf(2.8).compareTo(saved.getEaseFactor()));
    }

    // ===== gradeCard =====

    @Test
    void gradeCard_appliesSm2AndSchedulesNextDue() {
        // 初次评分 quality=4：EF 2.5+0.1-0.1=2.5，rep 0→1，间隔 1 天
        ReviewCard existing = card(CARD_ID, 2.5, 0, 0, LocalDate.now());
        when(reviewCardRepository.findById(CARD_ID)).thenReturn(Optional.of(existing));

        reviewService.gradeCard(USER_ID, CARD_ID, 4);

        ArgumentCaptor<ReviewCard> captor = ArgumentCaptor.forClass(ReviewCard.class);
        verify(reviewCardRepository).save(captor.capture());
        ReviewCard saved = captor.getValue();
        assertEquals(0, BigDecimal.valueOf(2.5).compareTo(saved.getEaseFactor()));
        assertEquals(1, saved.getIntervalDays());
        assertEquals(1, saved.getRepetition());
        assertEquals(LocalDate.now().plusDays(1), saved.getDueDate());
        assertNotNull(saved.getLastReviewedAt());
    }

    @Test
    void gradeCard_cardNotFound_throwsNotFound() {
        when(reviewCardRepository.findById(CARD_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> reviewService.gradeCard(USER_ID, CARD_ID, 4));

        assertEquals(ErrorCode.NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void gradeCard_otherUsersCard_throwsForbidden() {
        ReviewCard existing = card(CARD_ID, 2.5, 0, 0, LocalDate.now());
        existing.setUserId(999L);
        when(reviewCardRepository.findById(CARD_ID)).thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> reviewService.gradeCard(USER_ID, CARD_ID, 4));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    // ===== todayCards =====

    @Test
    void todayCards_mapsQuestionDetail_andSkipsUnavailableQuestions() {
        ReviewCard c1 = card(10L, 2.5, 0, 0, LocalDate.now());
        ReviewCard c2 = card(11L, 2.5, 0, 0, LocalDate.now());
        c2.setQuestionId(200L);
        when(reviewCardRepository.findByUserIdAndDueDateLessThanEqualOrderByDueDateAscIdAsc(
                USER_ID, LocalDate.now())).thenReturn(List.of(c1, c2));
        when(questionService.detail(USER_ID, QUESTION_ID, "practice")).thenReturn(detail(QUESTION_ID));
        // 题目已下架：跳过该卡片，不阻断整个队列
        when(questionService.detail(USER_ID, 200L, "practice"))
                .thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "题目不存在"));

        List<ReviewCardVO> result = reviewService.todayCards(USER_ID);

        assertEquals(1, result.size());
        assertEquals(10L, result.get(0).cardId());
        assertEquals(QUESTION_ID, result.get(0).question().id());
    }

    // ===== upcoming =====

    @Test
    void upcoming_fillsMissingDaysWithZero() {
        LocalDate today = LocalDate.now();
        when(reviewCardRepository.countGroupByDueDateBetween(
                any(), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.<Object[]>of(new Object[]{today.plusDays(2), 3L}));

        List<DueCountVO> result = reviewService.upcoming(USER_ID, 7);

        assertEquals(7, result.size());
        assertEquals(today, result.get(0).date());
        assertEquals(0, result.get(0).count());
        assertEquals(3, result.get(2).count());
        assertEquals(today.plusDays(6), result.get(6).date());
        assertTrue(result.stream().filter(d -> !d.date().equals(today.plusDays(2)))
                .allMatch(d -> d.count() == 0));
    }
}
