package com.example.learning.review.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.service.QuestionService;
import com.example.learning.review.dto.DueCountVO;
import com.example.learning.review.dto.ReviewCardVO;
import com.example.learning.review.entity.ReviewCard;
import com.example.learning.review.repository.ReviewCardRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SM-2 间隔重复复习服务：
 * 错题流建卡/重置 → 每日到期队列 → 评分调度（{@link Sm2}）。
 */
@Service
public class ReviewService {

    /** 新卡初始易记因子 */
    private static final BigDecimal INITIAL_EF = BigDecimal.valueOf(2.5);

    private final ReviewCardRepository reviewCardRepository;
    private final QuestionService questionService;

    public ReviewService(ReviewCardRepository reviewCardRepository, QuestionService questionService) {
        this.reviewCardRepository = reviewCardRepository;
        this.questionService = questionService;
    }

    /**
     * 错题建卡（幂等 upsert）：
     * 不存在 → 新建卡片，今天即到期（错题当天进入复习队列）；
     * 已存在 → 重置 repetition=0、间隔 1 天、明天到期（EF 保留，体现历史难度）。
     * 由错题 Redis Stream 消费线程调用。
     */
    @Transactional
    public void ensureCard(Long userId, Long questionId) {
        ReviewCard card = reviewCardRepository.findByUserIdAndQuestionId(userId, questionId)
                .orElse(null);
        if (card == null) {
            card = new ReviewCard();
            card.setUserId(userId);
            card.setQuestionId(questionId);
            card.setEaseFactor(INITIAL_EF);
            card.setIntervalDays(0);
            card.setRepetition(0);
            card.setDueDate(LocalDate.now());
        } else {
            card.setRepetition(0);
            card.setIntervalDays(1);
            card.setDueDate(LocalDate.now().plusDays(1));
        }
        reviewCardRepository.save(card);
    }

    /** 复习评分：校验归属 → SM-2 计算新调度 → 落库 */
    @Transactional
    public void gradeCard(Long userId, Long cardId, int quality) {
        ReviewCard card = reviewCardRepository.findById(cardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "复习卡片不存在"));
        if (!card.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权操作他人复习卡片");
        }
        Sm2.Result result = Sm2.apply(card.getEaseFactor().doubleValue(),
                card.getIntervalDays(), card.getRepetition(), quality);
        card.setEaseFactor(BigDecimal.valueOf(result.easeFactor()).setScale(2, RoundingMode.HALF_UP));
        card.setIntervalDays(result.intervalDays());
        card.setRepetition(result.repetition());
        card.setDueDate(LocalDate.now().plusDays(result.intervalDays()));
        card.setLastReviewedAt(LocalDateTime.now());
        reviewCardRepository.save(card);
    }

    /** 今日复习队列：到期日 <= 今天（含逾期）；题目已下架/删除的卡片跳过，不阻断队列 */
    public List<ReviewCardVO> todayCards(Long userId) {
        List<ReviewCard> cards = reviewCardRepository
                .findByUserIdAndDueDateLessThanEqualOrderByDueDateAscIdAsc(userId, LocalDate.now());
        List<ReviewCardVO> result = new ArrayList<>();
        for (ReviewCard card : cards) {
            try {
                result.add(new ReviewCardVO(card.getId(),
                        questionService.detail(userId, card.getQuestionId(), "practice")));
            } catch (BusinessException e) {
                // 题目不存在或已禁用：跳过
            }
        }
        return result;
    }

    /** 未来 days 天（含今天）到期分布，缺失日期补 0 */
    public List<DueCountVO> upcoming(Long userId, int days) {
        LocalDate start = LocalDate.now();
        LocalDate end = start.plusDays(days - 1L);
        Map<LocalDate, Long> counts = new HashMap<>();
        for (Object[] row : reviewCardRepository.countGroupByDueDateBetween(userId, start, end)) {
            counts.put((LocalDate) row[0], (Long) row[1]);
        }
        List<DueCountVO> result = new ArrayList<>(days);
        for (int i = 0; i < days; i++) {
            LocalDate date = start.plusDays(i);
            result.add(new DueCountVO(date, counts.getOrDefault(date, 0L)));
        }
        return result;
    }
}
