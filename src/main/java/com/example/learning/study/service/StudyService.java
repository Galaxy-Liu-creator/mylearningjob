package com.example.learning.study.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.PageResult;
import com.example.learning.common.util.TextUtils;
import com.example.learning.config.CacheConfig;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.entity.AnswerRecord;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.repository.AnswerRecordRepository;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.study.dto.AnswerRecordItemVO;
import com.example.learning.study.dto.DailyResourceCountDTO;
import com.example.learning.study.dto.FavoriteItemVO;
import com.example.learning.study.dto.RecordSetGroupVO;
import com.example.learning.study.dto.ResourceReadSummaryVO;
import com.example.learning.study.dto.ResourceReadTotalsDTO;
import com.example.learning.study.dto.StudyStatsVO;
import com.example.learning.study.dto.StudyTotalsDTO;
import com.example.learning.study.dto.WrongQuestionItemVO;
import com.example.learning.study.dto.WrongSetGroupVO;
import com.example.learning.study.entity.UserFavorite;
import com.example.learning.study.entity.WrongQuestion;
import com.example.learning.study.mapper.ResourceReadingMapper;
import com.example.learning.study.mapper.StudySetMapper;
import com.example.learning.study.mapper.StudyStatsMapper;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final StudySetMapper studySetMapper;
    private final DocumentImportTaskRepository taskRepository;
    private final SubjectService subjectService;
    private final ResourceReadingMapper resourceReadingMapper;

    public StudyService(UserFavoriteRepository favoriteRepository,
                        WrongQuestionRepository wrongQuestionRepository,
                        AnswerRecordRepository answerRecordRepository,
                        QuestionRepository questionRepository,
                        CategoryRepository categoryRepository,
                        StudyStatsMapper studyStatsMapper,
                        StudySetMapper studySetMapper,
                        DocumentImportTaskRepository taskRepository,
                        SubjectService subjectService) {
        this(favoriteRepository, wrongQuestionRepository, answerRecordRepository, questionRepository,
                categoryRepository, studyStatsMapper, studySetMapper, taskRepository, subjectService, null);
    }

    @Autowired
    public StudyService(UserFavoriteRepository favoriteRepository,
                        WrongQuestionRepository wrongQuestionRepository,
                        AnswerRecordRepository answerRecordRepository,
                        QuestionRepository questionRepository,
                        CategoryRepository categoryRepository,
                        StudyStatsMapper studyStatsMapper,
                        StudySetMapper studySetMapper,
                        DocumentImportTaskRepository taskRepository,
                        SubjectService subjectService,
                        ResourceReadingMapper resourceReadingMapper) {
        this.favoriteRepository = favoriteRepository;
        this.wrongQuestionRepository = wrongQuestionRepository;
        this.answerRecordRepository = answerRecordRepository;
        this.questionRepository = questionRepository;
        this.categoryRepository = categoryRepository;
        this.studyStatsMapper = studyStatsMapper;
        this.studySetMapper = studySetMapper;
        this.taskRepository = taskRepository;
        this.subjectService = subjectService;
        this.resourceReadingMapper = resourceReadingMapper;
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

    /** 4.4 错题本按套题分组汇总（taskId=null 组为散题；resolved/subjectId 可选过滤） */
    public List<WrongSetGroupVO> wrongSets(Long userId, Integer resolved, Long subjectId) {
        Collection<Long> categoryIds = subjectCategoryIdsOrNull(subjectId);
        if (subjectId != null && categoryIds == null) {
            return List.of();
        }
        return studySetMapper.selectWrongSets(userId, resolved, categoryIds);
    }

    /** 4.4 错题本（保留旧签名：无套题下钻） */
    public PageResult<WrongQuestionItemVO> wrongQuestions(Long userId, int page, int size,
                                                          String sort, Integer resolved, Long subjectId) {
        return wrongQuestions(userId, page, size, sort, resolved, subjectId, null, false);
    }

    /**
     * 4.4 错题本（分页，sort=recent|most，resolved 过滤；支持 subjectId 学科维度、
     * taskId 套题下钻、ungrouped 散题下钻三种互斥过滤）
     */
    public PageResult<WrongQuestionItemVO> wrongQuestions(Long userId, int page, int size,
                                                          String sort, Integer resolved, Long subjectId,
                                                          Long taskId, boolean ungrouped) {
        boolean filtered = taskId != null || ungrouped || subjectId != null;
        Collection<Long> questionIds = null;
        if (taskId != null) {
            questionIds = setQuestionIds(taskId);
        } else if (ungrouped) {
            questionIds = ungroupedWrongQuestionIds(userId, subjectId);
        } else if (subjectId != null) {
            questionIds = subjectQuestionIds(subjectId);
        }
        if (filtered && (questionIds == null || questionIds.isEmpty())) {
            return PageResult.of(List.of(), 0L, page, size);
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

    /** 4.6 答题历史按套题分组汇总（taskId=null 组为散题；subjectId 可选过滤） */
    public List<RecordSetGroupVO> recordSets(Long userId, Long subjectId) {
        Collection<Long> categoryIds = subjectCategoryIdsOrNull(subjectId);
        if (subjectId != null && categoryIds == null) {
            return List.of();
        }
        return studySetMapper.selectRecordSets(userId, categoryIds);
    }

    /** 4.6 答题历史（保留旧签名：无套题下钻） */
    public PageResult<AnswerRecordItemVO> records(Long userId, int page, int size, Long subjectId) {
        return records(userId, page, size, subjectId, null, false);
    }

    /** 4.6 答题历史（分页；支持 subjectId 学科维度、taskId 套题下钻、ungrouped 散题下钻三种互斥过滤） */
    public PageResult<AnswerRecordItemVO> records(Long userId, int page, int size, Long subjectId,
                                                  Long taskId, boolean ungrouped) {
        boolean filtered = taskId != null || ungrouped || subjectId != null;
        Collection<Long> questionIds = null;
        if (taskId != null) {
            questionIds = setQuestionIds(taskId);
        } else if (ungrouped) {
            questionIds = ungroupedRecordQuestionIds(userId, subjectId);
        } else if (subjectId != null) {
            questionIds = subjectQuestionIds(subjectId);
        }
        if (filtered && (questionIds == null || questionIds.isEmpty())) {
            return PageResult.of(List.of(), 0L, page, size);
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

    /** 4.6c 讲义阅读学习记录（按讲义汇总，支持学科过滤与分页） */
    @Transactional(readOnly = true)
    public PageResult<ResourceReadSummaryVO> resourceReads(Long userId, int page, int size, Long subjectId) {
        if (resourceReadingMapper == null) {
            return PageResult.of(List.of(), 0L, page, size);
        }
        int safePage = Math.max(page, 1);
        int safeSize = Math.max(1, Math.min(size, 100));
        long total = resourceReadingMapper.countDistinctResources(userId, subjectId);
        if (total == 0) {
            return PageResult.of(List.of(), 0L, safePage, safeSize);
        }
        int offset = (safePage - 1) * safeSize;
        List<ResourceReadSummaryVO> records = resourceReadingMapper.selectReadSummaries(userId, subjectId, offset, safeSize);
        return PageResult.of(records, total, safePage, safeSize);
    }

    /** 4.7 个人统计（缓存 5 分钟；sync 防击穿：并发首查只放一个线程进 DB；合并答题与讲义阅读记录） */
    @Cacheable(cacheNames = CacheConfig.CACHE_STUDY_STATS, key = "#userId", sync = true)
    public StudyStatsVO stats(Long userId) {
        LocalDate today = LocalDate.now();
        StudyTotalsDTO totals = studyStatsMapper.selectTotals(userId, today.atStartOfDay());
        long totalAnswered = totals.totalAnswered();
        long totalCorrect = totals.totalCorrect();
        double accuracy = totalAnswered == 0 ? 0.0
                : Math.round(totalCorrect * 1000.0 / totalAnswered) / 10.0;

        ResourceReadTotalsDTO resourceTotals = resourceReadingMapper == null
                ? new ResourceReadTotalsDTO(0L, 0L, 0L)
                : resourceReadingMapper.selectTotals(userId, today);
        long totalResourcesRead = resourceTotals == null ? 0L : resourceTotals.totalResourcesRead();
        long todayResourcesRead = resourceTotals == null ? 0L : resourceTotals.todayResourcesRead();
        long totalReadSeconds = resourceTotals == null ? 0L : resourceTotals.totalReadSeconds();

        // streakDays：近 365 天去重答题日期与讲义阅读日期并集，统一计入连续学习天数
        LocalDate streakFrom = today.minusDays(365);
        Set<LocalDate> studyDates = new HashSet<>(
                studyStatsMapper.selectAnswerDates(userId, streakFrom.atStartOfDay()));
        if (resourceReadingMapper != null) {
            List<LocalDate> readDates = resourceReadingMapper.selectReadDates(userId, streakFrom);
            if (readDates != null) {
                studyDates.addAll(readDates);
            }
        }
        int streakDays = 0;
        LocalDate cursor = studyDates.contains(today) ? today : today.minusDays(1);
        while (studyDates.contains(cursor)) {
            streakDays++;
            cursor = cursor.minusDays(1);
        }

        long favoriteCount = favoriteRepository.countByUserId(userId);
        long wrongCount = wrongQuestionRepository.countByUserIdAndResolved(userId, 0);

        List<StudyStatsVO.DailyStat> daily = loadDailyStats(userId, today, 30);
        return new StudyStatsVO(totalAnswered, totalCorrect, accuracy, totals.todayAnswered(),
                streakDays, favoriteCount, wrongCount,
                totalResourcesRead, todayResourcesRead, totalReadSeconds, daily);
    }

    /** Bounded, user-scoped daily series; fresh reads avoid adding a second cache invalidation contract. */
    @Transactional(readOnly = true)
    public List<StudyStatsVO.DailyStat> dailyStats(Long userId, int days) {
        if (days < 1 || days > 366) throw new BusinessException(ErrorCode.PARAM_ERROR, "days 必须在 1 到 366 之间");
        return loadDailyStats(userId, LocalDate.now(), days);
    }

    private List<StudyStatsVO.DailyStat> loadDailyStats(Long userId, LocalDate today, int days) {
        LocalDate from = today.minusDays(days - 1L);
        Map<LocalDate, StudyStatsVO.DailyStat> dailyMap = studyStatsMapper.selectDailyStats(userId, from.atStartOfDay())
                .stream().collect(Collectors.toMap(StudyStatsVO.DailyStat::date, Function.identity()));
        Map<LocalDate, Long> resourceCountMap = resourceReadingMapper == null
                ? Map.of()
                : resourceReadingMapper.selectDailyCounts(userId, from)
                        .stream().collect(Collectors.toMap(DailyResourceCountDTO::date, DailyResourceCountDTO::resourceCount));
        List<StudyStatsVO.DailyStat> daily = new ArrayList<>(days);
        for (LocalDate date = from; !date.isAfter(today); date = date.plusDays(1)) {
            StudyStatsVO.DailyStat answer = dailyMap.get(date);
            long count = answer == null ? 0L : answer.count();
            long correct = answer == null ? 0L : answer.correct();
            long resCount = resourceCountMap.getOrDefault(date, 0L);
            daily.add(new StudyStatsVO.DailyStat(date, count, correct, resCount));
        }
        return daily;
    }

    // ===== helpers =====

    /** 套题(taskId)→其题目 id 集合；套题不存在或无题返回 null（调用方据此返回空页） */
    private Collection<Long> setQuestionIds(Long taskId) {
        DocumentImportTask task = taskRepository.findById(taskId).orElse(null);
        if (task == null || task.getStatus() != TaskStatus.PUBLISHED
                || task.getImportType() != ImportType.QUESTION_BANK || task.getStoredFileId() == null) {
            return null;
        }
        List<Long> ids = questionRepository
                .findByStatusAndSourceStoredFileIdOrderByIdAsc(1, task.getStoredFileId())
                .stream().map(Question::getId).toList();
        return ids.isEmpty() ? null : ids;
    }

    /** 散题：有答题记录但不属于任何已发布套题的题目 id（subjectId 非空时限定学科分类） */
    private Collection<Long> ungroupedRecordQuestionIds(Long userId, Long subjectId) {
        Collection<Long> categoryIds = subjectCategoryIdsOrNull(subjectId);
        if (subjectId != null && categoryIds == null) {
            return null;
        }
        List<Long> ids = studySetMapper.selectRecordUngroupedQuestionIds(userId, categoryIds);
        return ids.isEmpty() ? null : ids;
    }

    /** 散题：有错题记录但不属于任何已发布套题的题目 id（subjectId 非空时限定学科分类） */
    private Collection<Long> ungroupedWrongQuestionIds(Long userId, Long subjectId) {
        Collection<Long> categoryIds = subjectCategoryIdsOrNull(subjectId);
        if (subjectId != null && categoryIds == null) {
            return null;
        }
        List<Long> ids = studySetMapper.selectWrongUngroupedQuestionIds(userId, categoryIds);
        return ids.isEmpty() ? null : ids;
    }

    /** 学科→分类 id 集合；无 subjectId 返回 null（不过滤），学科无分类返回 null（调用方据此判定空） */
    private Collection<Long> subjectCategoryIdsOrNull(Long subjectId) {
        if (subjectId == null) {
            return null;
        }
        Set<Long> categoryIds = subjectService.subjectCategoryIds(subjectId);
        return categoryIds.isEmpty() ? null : categoryIds;
    }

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
