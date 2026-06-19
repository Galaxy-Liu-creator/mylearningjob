package com.example.learning.study.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.PageResult;
import com.example.learning.common.util.TextUtils;
import com.example.learning.config.CacheConfig;
import com.example.learning.question.entity.AnswerRecord;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.repository.AnswerRecordRepository;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.study.dto.AnswerRecordItemVO;
import com.example.learning.study.dto.FavoriteItemVO;
import com.example.learning.study.dto.StudyStatsVO;
import com.example.learning.study.dto.StudyTotalsDTO;
import com.example.learning.study.dto.WrongQuestionItemVO;
import com.example.learning.study.entity.UserFavorite;
import com.example.learning.study.entity.WrongQuestion;
import com.example.learning.study.mapper.StudyStatsMapper;
import com.example.learning.study.repository.UserFavoriteRepository;
import com.example.learning.study.repository.WrongQuestionRepository;
import com.example.learning.subject.service.SubjectService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class StudyService {

    private final UserFavoriteRepository favoriteRepository;
    private final WrongQuestionRepository wrongQuestionRepository;
    private final AnswerRecordRepository answerRecordRepository;
    private final QuestionRepository questionRepository;
    private final CategoryRepository categoryRepository;
    private final StudyStatsMapper studyStatsMapper;
    private final SubjectService subjectService;

    public StudyService(UserFavoriteRepository favoriteRepository,
                        WrongQuestionRepository wrongQuestionRepository,
                        AnswerRecordRepository answerRecordRepository,
                        QuestionRepository questionRepository,
                        CategoryRepository categoryRepository,
                        StudyStatsMapper studyStatsMapper,
                        SubjectService subjectService) {
        this.favoriteRepository = favoriteRepository;
        this.wrongQuestionRepository = wrongQuestionRepository;
        this.answerRecordRepository = answerRecordRepository;
        this.questionRepository = questionRepository;
        this.categoryRepository = categoryRepository;
        this.studyStatsMapper = studyStatsMapper;
        this.subjectService = subjectService;
    }

    /** 4.1 收藏（幂等）；变更收藏数触发个人统计缓存失效 */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_STUDY_STATS, key = "#userId")
    public void addFavorite(Long userId, Long questionId) {
        if (favoriteRepository.existsByUserIdAndQuestionId(userId, questionId)) {
            return;
        }
        questionRepository.findById(questionId)
                .filter(q -> q.getStatus() != null && q.getStatus() == 1)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "题目不存在"));
        UserFavorite favorite = new UserFavorite();
        favorite.setUserId(userId);
        favorite.setQuestionId(questionId);
        favoriteRepository.save(favorite);
    }

    /** 4.2 取消收藏；变更收藏数触发个人统计缓存失效 */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_STUDY_STATS, key = "#userId")
    public void removeFavorite(Long userId, Long questionId) {
        favoriteRepository.deleteByUserIdAndQuestionId(userId, questionId);
    }

    /** 4.3 我的收藏（分页） */
    public PageResult<FavoriteItemVO> favorites(Long userId, int page, int size) {
        Page<UserFavorite> result = favoriteRepository.findByUserIdOrderByCreatedAtDesc(
                userId, PageRequest.of(Math.max(page - 1, 0), size));
        Map<Long, Question> questions = questionMap(result.getContent().stream()
                .map(UserFavorite::getQuestionId).toList());
        Map<Long, String> categoryNames = categoryNames(questions.values());

        List<FavoriteItemVO> records = result.getContent().stream().map(f -> {
            Question q = questions.get(f.getQuestionId());
            return new FavoriteItemVO(f.getId(), f.getQuestionId(),
                    q == null ? null : q.getType(),
                    q == null ? "" : TextUtils.brief(q.getContent()),
                    q == null ? "" : categoryNames.getOrDefault(q.getCategoryId(), ""),
                    q == null ? null : q.getDifficulty(),
                    f.getCreatedAt());
        }).toList();
        return PageResult.of(records, result.getTotalElements(), page, size);
    }

    /** 4.4 错题本（分页，sort=recent|most，resolved 过滤，subjectId 学科维度过滤） */
    public PageResult<WrongQuestionItemVO> wrongQuestions(Long userId, int page, int size,
                                                          String sort, Integer resolved, Long subjectId) {
        Collection<Long> questionIds = null;
        if (subjectId != null) {
            questionIds = subjectQuestionIds(subjectId);
            if (questionIds == null) {
                return PageResult.of(List.of(), 0L, page, size);
            }
        }
        Sort order = "most".equalsIgnoreCase(sort)
                ? Sort.by(Sort.Direction.DESC, "wrongCount").and(Sort.by(Sort.Direction.DESC, "lastWrongAt"))
                : Sort.by(Sort.Direction.DESC, "lastWrongAt");
        PageRequest pageRequest = PageRequest.of(Math.max(page - 1, 0), size, order);

        Page<WrongQuestion> result;
        if (questionIds == null) {
            result = resolved == null
                    ? wrongQuestionRepository.findByUserId(userId, pageRequest)
                    : wrongQuestionRepository.findByUserIdAndResolved(userId, resolved, pageRequest);
        } else {
            result = resolved == null
                    ? wrongQuestionRepository.findByUserIdAndQuestionIdIn(userId, questionIds, pageRequest)
                    : wrongQuestionRepository.findByUserIdAndResolvedAndQuestionIdIn(userId, resolved, questionIds, pageRequest);
        }

        Map<Long, Question> questions = questionMap(result.getContent().stream()
                .map(WrongQuestion::getQuestionId).toList());
        Map<Long, String> categoryNames = categoryNames(questions.values());

        List<WrongQuestionItemVO> records = result.getContent().stream().map(w -> {
            Question q = questions.get(w.getQuestionId());
            return new WrongQuestionItemVO(w.getId(), w.getQuestionId(),
                    q == null ? null : q.getType(),
                    q == null ? "" : TextUtils.brief(q.getContent()),
                    q == null ? "" : categoryNames.getOrDefault(q.getCategoryId(), ""),
                    w.getWrongCount(), w.getLastWrongAt(), w.getResolved());
        }).toList();
        return PageResult.of(records, result.getTotalElements(), page, size);
    }

    /** 4.5 移出错题本 */
    @Transactional
    public void removeWrongQuestion(Long userId, Long questionId) {
        wrongQuestionRepository.deleteByUserIdAndQuestionId(userId, questionId);
    }

    /** 4.6 答题历史（分页，subjectId 学科维度过滤） */
    public PageResult<AnswerRecordItemVO> records(Long userId, int page, int size, Long subjectId) {
        Collection<Long> questionIds = null;
        if (subjectId != null) {
            questionIds = subjectQuestionIds(subjectId);
            if (questionIds == null) {
                return PageResult.of(List.of(), 0L, page, size);
            }
        }
        PageRequest pageRequest = PageRequest.of(Math.max(page - 1, 0), size);
        Page<AnswerRecord> result = questionIds == null
                ? answerRecordRepository.findByUserIdOrderByCreatedAtDesc(userId, pageRequest)
                : answerRecordRepository.findByUserIdAndQuestionIdInOrderByCreatedAtDesc(userId, questionIds, pageRequest);

        Map<Long, Question> questions = questionMap(result.getContent().stream()
                .map(AnswerRecord::getQuestionId).toList());

        List<AnswerRecordItemVO> records = result.getContent().stream().map(r -> {
            Question q = questions.get(r.getQuestionId());
            return new AnswerRecordItemVO(r.getId(), r.getQuestionId(),
                    q == null ? null : q.getType(),
                    q == null ? "" : TextUtils.brief(q.getContent()),
                    r.getCorrect(), r.getUserAnswer(), r.getTimeSpent(), r.getCreatedAt());
        }).toList();
        return PageResult.of(records, result.getTotalElements(), page, size);
    }

    /** 4.7 个人统计（缓存 5 分钟；sync 防击穿：并发首查只放一个线程进 DB；聚合 SQL 走 MyBatis） */
    @Cacheable(cacheNames = CacheConfig.CACHE_STUDY_STATS, key = "#userId", sync = true)
    public StudyStatsVO stats(Long userId) {
        LocalDate today = LocalDate.now();
        StudyTotalsDTO totals = studyStatsMapper.selectTotals(userId, today.atStartOfDay());
        long totalAnswered = totals.totalAnswered();
        long totalCorrect = totals.totalCorrect();
        double accuracy = totalAnswered == 0 ? 0.0
                : Math.round(totalCorrect * 1000.0 / totalAnswered) / 10.0;

        // streakDays：近 365 天去重答题日期，在 Java 端计算连续天数
        Set<LocalDate> answerDates = new HashSet<>(
                studyStatsMapper.selectAnswerDates(userId, today.minusDays(365).atStartOfDay()));
        int streakDays = 0;
        LocalDate cursor = answerDates.contains(today) ? today : today.minusDays(1);
        while (answerDates.contains(cursor)) {
            streakDays++;
            cursor = cursor.minusDays(1);
        }

        long favoriteCount = favoriteRepository.countByUserId(userId);
        long wrongCount = wrongQuestionRepository.countByUserIdAndResolved(userId, 0);

        // 近 30 天每日刷题量，缺失日期补 0
        LocalDate from = today.minusDays(29);
        Map<LocalDate, StudyStatsVO.DailyStat> dailyMap =
                studyStatsMapper.selectDailyStats(userId, from.atStartOfDay()).stream()
                        .collect(Collectors.toMap(StudyStatsVO.DailyStat::date, Function.identity()));
        List<StudyStatsVO.DailyStat> daily = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(today); date = date.plusDays(1)) {
            daily.add(dailyMap.getOrDefault(date, new StudyStatsVO.DailyStat(date, 0L, 0L)));
        }
        return new StudyStatsVO(totalAnswered, totalCorrect, accuracy, totals.todayAnswered(),
                streakDays, favoriteCount, wrongCount, daily);
    }

    // ===== helpers =====

    /** 学科维度过滤的 questionId 集合；学科无题库返回 null（调用方据此返回空页） */
    private Collection<Long> subjectQuestionIds(Long subjectId) {
        Set<Long> categoryIds = subjectService.subjectCategoryIds(subjectId);
        if (categoryIds.isEmpty()) {
            return null;
        }
        List<Long> ids = questionRepository.findIdsByCategoryIds(categoryIds);
        return ids.isEmpty() ? null : ids;
    }

    private Map<Long, Question> questionMap(Collection<Long> questionIds) {
        if (questionIds.isEmpty()) {
            return Map.of();
        }
        return questionRepository.findAllById(new HashSet<>(questionIds)).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
    }

    private Map<Long, String> categoryNames(Collection<Question> questions) {
        Set<Long> categoryIds = questions.stream().map(Question::getCategoryId).collect(Collectors.toSet());
        if (categoryIds.isEmpty()) {
            return Map.of();
        }
        return categoryRepository.findAllById(categoryIds).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
    }
}
