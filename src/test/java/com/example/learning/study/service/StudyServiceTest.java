package com.example.learning.study.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.PageResult;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.AnswerRecordRepository;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.study.dto.WrongQuestionItemVO;
import com.example.learning.study.entity.UserFavorite;
import com.example.learning.study.entity.WrongQuestion;
import com.example.learning.study.dto.DailyResourceCountDTO;
import com.example.learning.study.dto.ResourceReadSummaryVO;
import com.example.learning.study.dto.ResourceReadTotalsDTO;
import com.example.learning.study.dto.StudyStatsVO;
import com.example.learning.study.dto.StudyTotalsDTO;
import com.example.learning.study.mapper.ResourceReadingMapper;
import com.example.learning.study.mapper.StudySetMapper;
import com.example.learning.study.mapper.StudyStatsMapper;
import com.example.learning.study.repository.UserFavoriteRepository;
import com.example.learning.study.repository.WrongQuestionRepository;
import com.example.learning.subject.service.SubjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * StudyService 收藏与错题本的纯 Mockito 单元测试。
 */
@ExtendWith(MockitoExtension.class)
class StudyServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long QUESTION_ID = 100L;

    @Mock
    private UserFavoriteRepository favoriteRepository;

    @Mock
    private WrongQuestionRepository wrongQuestionRepository;

    @Mock
    private AnswerRecordRepository answerRecordRepository;

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private StudyStatsMapper studyStatsMapper;

    @Mock
    private StudySetMapper studySetMapper;

    @Mock
    private DocumentImportTaskRepository taskRepository;

    @Mock
    private SubjectService subjectService;

    @Mock
    private ResourceReadingMapper resourceReadingMapper;

    private StudyService studyService;

    @BeforeEach
    void setUp() {
        studyService = new StudyService(favoriteRepository, wrongQuestionRepository,
                answerRecordRepository, questionRepository, categoryRepository,
                studyStatsMapper, studySetMapper, taskRepository, subjectService, resourceReadingMapper);
    }

    private Question question(Long id, Integer status) {
        Question q = new Question();
        q.setId(id);
        q.setCategoryId(10L);
        q.setType(QuestionType.SINGLE);
        q.setContent("题干" + id);
        q.setStatus(status);
        return q;
    }

    // ===== 收藏 =====

    @Test
    void addFavorite_alreadyFavorited_isIdempotent() {
        when(favoriteRepository.existsByUserIdAndQuestionId(USER_ID, QUESTION_ID)).thenReturn(true);

        assertDoesNotThrow(() -> studyService.addFavorite(USER_ID, QUESTION_ID));

        verify(favoriteRepository, never()).save(any());
        verifyNoInteractions(questionRepository);
    }

    @Test
    void addFavorite_newFavorite_savesRecord() {
        when(favoriteRepository.existsByUserIdAndQuestionId(USER_ID, QUESTION_ID)).thenReturn(false);
        when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(question(QUESTION_ID, 1)));

        studyService.addFavorite(USER_ID, QUESTION_ID);

        ArgumentCaptor<UserFavorite> captor = ArgumentCaptor.forClass(UserFavorite.class);
        verify(favoriteRepository).save(captor.capture());
        assertEquals(USER_ID, captor.getValue().getUserId());
        assertEquals(QUESTION_ID, captor.getValue().getQuestionId());
    }

    @Test
    void addFavorite_questionMissing_throwsNotFound() {
        when(favoriteRepository.existsByUserIdAndQuestionId(USER_ID, QUESTION_ID)).thenReturn(false);
        when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> studyService.addFavorite(USER_ID, QUESTION_ID));

        assertEquals(ErrorCode.NOT_FOUND, ex.getErrorCode());
        verify(favoriteRepository, never()).save(any());
    }

    @Test
    void addFavorite_disabledQuestion_throwsNotFound() {
        when(favoriteRepository.existsByUserIdAndQuestionId(USER_ID, QUESTION_ID)).thenReturn(false);
        when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(question(QUESTION_ID, 0)));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> studyService.addFavorite(USER_ID, QUESTION_ID));

        assertEquals(ErrorCode.NOT_FOUND, ex.getErrorCode());
        verify(favoriteRepository, never()).save(any());
    }

    @Test
    void removeFavorite_delegatesDelete() {
        studyService.removeFavorite(USER_ID, QUESTION_ID);

        verify(favoriteRepository).deleteByUserIdAndQuestionId(USER_ID, QUESTION_ID);
    }

    // ===== 错题本查询 =====

    private WrongQuestion wrong(Long id, Long questionId, int wrongCount, int resolved) {
        WrongQuestion w = new WrongQuestion();
        w.setId(id);
        w.setUserId(USER_ID);
        w.setQuestionId(questionId);
        w.setWrongCount(wrongCount);
        w.setResolved(resolved);
        w.setLastWrongAt(LocalDateTime.of(2026, 7, 1, 12, 0));
        return w;
    }

    @Test
    void wrongQuestions_resolvedFilter_usesResolvedQueryAndRecentSort() {
        WrongQuestion w = wrong(1L, QUESTION_ID, 3, 0);
        when(wrongQuestionRepository.findByUserIdAndResolved(eq(USER_ID), eq(0), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(w)));
        when(questionRepository.findAllById(anyCollection())).thenReturn(List.of());

        PageResult<WrongQuestionItemVO> result =
                studyService.wrongQuestions(USER_ID, 1, 10, "recent", 0, null);

        assertEquals(1, result.records().size());
        assertEquals(0, result.records().get(0).resolved());
        assertEquals(3, result.records().get(0).wrongCount());

        ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(wrongQuestionRepository).findByUserIdAndResolved(eq(USER_ID), eq(0), pageCaptor.capture());
        Sort.Order order = pageCaptor.getValue().getSort().getOrderFor("lastWrongAt");
        assertNotNull(order);
        assertEquals(Sort.Direction.DESC, order.getDirection());
    }

    @Test
    void wrongQuestions_sortMost_ordersByWrongCountFirst() {
        when(wrongQuestionRepository.findByUserId(eq(USER_ID), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        studyService.wrongQuestions(USER_ID, 1, 10, "most", null, null);

        ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(wrongQuestionRepository).findByUserId(eq(USER_ID), pageCaptor.capture());
        List<Sort.Order> orders = pageCaptor.getValue().getSort().toList();
        assertEquals("wrongCount", orders.get(0).getProperty());
        assertEquals(Sort.Direction.DESC, orders.get(0).getDirection());
        assertEquals("lastWrongAt", orders.get(1).getProperty());
    }

    @Test
    void wrongQuestions_subjectWithoutQuestionBank_returnsEmptyPage() {
        when(subjectService.subjectCategoryIds(9L)).thenReturn(Set.of());

        PageResult<WrongQuestionItemVO> result =
                studyService.wrongQuestions(USER_ID, 1, 10, "recent", null, 9L);

        assertEquals(0, result.total());
        assertTrue(result.records().isEmpty());
        verifyNoInteractions(wrongQuestionRepository);
    }

    @Test
    void wrongQuestions_subjectFilter_restrictsByQuestionIdsAndEnrichesVO() {
        when(subjectService.subjectCategoryIds(9L)).thenReturn(Set.of(10L));
        when(questionRepository.findIdsByCategoryIds(Set.of(10L))).thenReturn(List.of(QUESTION_ID));
        WrongQuestion w = wrong(1L, QUESTION_ID, 2, 0);
        when(wrongQuestionRepository.findByUserIdAndQuestionIdIn(
                eq(USER_ID), eq(List.of(QUESTION_ID)), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(w)));
        when(questionRepository.findAllById(anyCollection()))
                .thenReturn(List.of(question(QUESTION_ID, 1)));
        Category category = new Category();
        category.setId(10L);
        category.setName("网络层");
        when(categoryRepository.findAllById(Set.of(10L))).thenReturn(List.of(category));

        PageResult<WrongQuestionItemVO> result =
                studyService.wrongQuestions(USER_ID, 1, 10, "recent", null, 9L);

        assertEquals(1, result.records().size());
        WrongQuestionItemVO vo = result.records().get(0);
        assertEquals(QUESTION_ID, vo.questionId());
        assertEquals(QuestionType.SINGLE, vo.type());
        assertEquals("网络层", vo.categoryName());
        assertEquals(2, vo.wrongCount());
    }

    // ===== 移出错题本 =====

    @Test
    void removeWrongQuestion_delegatesDelete() {
        studyService.removeWrongQuestion(USER_ID, QUESTION_ID);

        verify(wrongQuestionRepository).deleteByUserIdAndQuestionId(USER_ID, QUESTION_ID);
    }

    // ===== 统计：纳入讲义阅读 =====

    @Test
    void stats_mergesLectureReadsIntoTotalsStreakAndDailySeries() {
        java.time.LocalDate today = java.time.LocalDate.now();
        java.time.LocalDate yesterday = today.minusDays(1);

        when(studyStatsMapper.selectTotals(eq(USER_ID), any())).thenReturn(new StudyTotalsDTO(2L, 2L, 0L));
        when(studyStatsMapper.selectAnswerDates(eq(USER_ID), any())).thenReturn(List.of(yesterday));
        when(studyStatsMapper.selectDailyStats(eq(USER_ID), any()))
                .thenReturn(List.of(new StudyStatsVO.DailyStat(yesterday, 2L, 2L)));

        when(resourceReadingMapper.selectTotals(USER_ID, today))
                .thenReturn(new ResourceReadTotalsDTO(3L, 1L, 420L));
        when(resourceReadingMapper.selectReadDates(eq(USER_ID), any()))
                .thenReturn(List.of(today));
        when(resourceReadingMapper.selectDailyCounts(eq(USER_ID), any()))
                .thenReturn(List.of(new DailyResourceCountDTO(today, 1L)));

        when(favoriteRepository.countByUserId(USER_ID)).thenReturn(0L);
        when(wrongQuestionRepository.countByUserIdAndResolved(USER_ID, 0)).thenReturn(0L);

        StudyStatsVO stats = studyService.stats(USER_ID);

        assertEquals(2L, stats.totalAnswered());
        assertEquals(3L, stats.totalResourcesRead());
        assertEquals(1L, stats.todayResourcesRead());
        assertEquals(420L, stats.totalReadSeconds());
        // 昨天刷题 + 今天读讲义 -> 连续学习 2 天
        assertEquals(2, stats.streakDays());
        StudyStatsVO.DailyStat todayStat = stats.daily().get(stats.daily().size() - 1);
        assertEquals(today, todayStat.date());
        assertEquals(0L, todayStat.count());
        assertEquals(1L, todayStat.resourceCount());
    }

    @Test
    void resourceReads_returnsPagedLectureSummaries() {
        when(resourceReadingMapper.countDistinctResources(USER_ID, 5L)).thenReturn(1L);
        ResourceReadSummaryVO summary = new ResourceReadSummaryVO(
                2L, 5L, "操作系统", "第一章 操作系统概述", 180L, 2L, 10, 25, java.time.LocalDateTime.now());
        when(resourceReadingMapper.selectReadSummaries(USER_ID, 5L, 0, 10)).thenReturn(List.of(summary));

        PageResult<ResourceReadSummaryVO> page = studyService.resourceReads(USER_ID, 1, 10, 5L);

        assertEquals(1L, page.total());
        assertEquals("第一章 操作系统概述", page.records().get(0).title());
        assertEquals(10, page.records().get(0).maxBlockSort());
    }
}
