package com.example.learning.admin.service;

import com.example.learning.admin.dto.DateCountDTO;
import com.example.learning.admin.dto.OverviewVO;
import com.example.learning.admin.dto.TopWrongRowDTO;
import com.example.learning.admin.dto.TopWrongVO;
import com.example.learning.admin.dto.TrendVO;
import com.example.learning.admin.mapper.AdminStatsMapper;
import com.example.learning.common.util.TextUtils;
import com.example.learning.config.AsyncConfig;
import com.example.learning.config.CacheConfig;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AdminStatsService {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final AdminStatsMapper adminStatsMapper;
    private final QuestionRepository questionRepository;
    private final CategoryRepository categoryRepository;
    private final Executor statsExecutor;

    public AdminStatsService(AdminStatsMapper adminStatsMapper,
                             QuestionRepository questionRepository,
                             CategoryRepository categoryRepository,
                             @Qualifier(AsyncConfig.STATS_EXECUTOR) Executor statsExecutor) {
        this.adminStatsMapper = adminStatsMapper;
        this.questionRepository = questionRepository;
        this.categoryRepository = categoryRepository;
        this.statsExecutor = statsExecutor;
    }

    /**
     * 5.3.1 看板概览（缓存 5 分钟，sync 防击穿）。
     * 6 个相互独立的 count 在 statsExecutor 上并行执行后聚合，整体耗时 ≈ 最慢一条 SQL。
     */
    @Cacheable(cacheNames = CacheConfig.CACHE_ADMIN_OVERVIEW, sync = true)
    public OverviewVO overview() {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        CompletableFuture<Long> userCount =
                CompletableFuture.supplyAsync(adminStatsMapper::countUsers, statsExecutor);
        CompletableFuture<Long> questionCount =
                CompletableFuture.supplyAsync(adminStatsMapper::countQuestions, statsExecutor);
        CompletableFuture<Long> todayActiveUsers =
                CompletableFuture.supplyAsync(() -> adminStatsMapper.countActiveUsersSince(todayStart), statsExecutor);
        CompletableFuture<Long> todayAnswerCount =
                CompletableFuture.supplyAsync(() -> adminStatsMapper.countAnswersSince(todayStart), statsExecutor);
        CompletableFuture<Long> totalAnswerCount =
                CompletableFuture.supplyAsync(adminStatsMapper::countAllAnswers, statsExecutor);
        CompletableFuture<Long> totalCorrect =
                CompletableFuture.supplyAsync(adminStatsMapper::countCorrectAnswers, statsExecutor);
        CompletableFuture.allOf(userCount, questionCount, todayActiveUsers,
                todayAnswerCount, totalAnswerCount, totalCorrect).join();

        long answers = totalAnswerCount.join();
        double accuracy = answers == 0 ? 0.0
                : Math.round(totalCorrect.join() * 1000.0 / answers) / 10.0;
        return new OverviewVO(userCount.join(), questionCount.join(), todayActiveUsers.join(),
                todayAnswerCount.join(), answers, accuracy);
    }

    /** 5.3.2 注册与答题趋势（缺日补0，缓存 5 分钟，sync 防击穿） */
    @Cacheable(cacheNames = CacheConfig.CACHE_ADMIN_TREND, key = "#days", sync = true)
    public TrendVO trend(int days) {
        int range = Math.min(Math.max(days, 1), 90);
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(range - 1L);
        LocalDateTime fromStart = from.atStartOfDay();

        Map<LocalDate, Long> registrationMap = toDateMap(adminStatsMapper.countRegistrationsByDate(fromStart));
        Map<LocalDate, Long> answerMap = toDateMap(adminStatsMapper.countAnswersByDate(fromStart));

        List<String> dates = new ArrayList<>(range);
        List<Long> registrations = new ArrayList<>(range);
        List<Long> answers = new ArrayList<>(range);
        for (LocalDate date = from; !date.isAfter(today); date = date.plusDays(1)) {
            dates.add(date.format(DATE_FORMAT));
            registrations.add(registrationMap.getOrDefault(date, 0L));
            answers.add(answerMap.getOrDefault(date, 0L));
        }
        return new TrendVO(dates, registrations, answers);
    }

    /** 5.3.3 高频错题排行 */
    public List<TopWrongVO> topWrong(int limit) {
        int top = Math.min(Math.max(limit, 1), 50);
        List<TopWrongRowDTO> rows = adminStatsMapper.selectTopWrong(top);
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<Long> questionIds = rows.stream()
                .map(TopWrongRowDTO::questionId)
                .collect(Collectors.toSet());
        Map<Long, Question> questions = questionRepository.findAllById(questionIds).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        Set<Long> categoryIds = questions.values().stream()
                .map(Question::getCategoryId).collect(Collectors.toSet());
        Map<Long, String> categoryNames = categoryIds.isEmpty() ? Map.of()
                : categoryRepository.findAllById(categoryIds).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));

        List<TopWrongVO> result = new ArrayList<>();
        for (TopWrongRowDTO row : rows) {
            double wrongRate = row.totalCount() == 0 ? 0.0
                    : Math.round(row.wrongCount() * 1000.0 / row.totalCount()) / 10.0;
            Question question = questions.get(row.questionId());
            result.add(new TopWrongVO(row.questionId(),
                    question == null ? "" : TextUtils.brief(question.getContent()),
                    question == null ? null : question.getType(),
                    question == null ? "" : categoryNames.getOrDefault(question.getCategoryId(), ""),
                    row.wrongCount(), wrongRate));
        }
        return result;
    }

    private Map<LocalDate, Long> toDateMap(List<DateCountDTO> rows) {
        return rows.stream().collect(Collectors.toMap(DateCountDTO::date, DateCountDTO::count));
    }
}
