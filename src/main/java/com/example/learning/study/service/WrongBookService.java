package com.example.learning.study.service;

import com.example.learning.config.CacheConfig;
import com.example.learning.review.service.ReviewService;
import com.example.learning.study.repository.WrongQuestionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 错题本联动：根据判分结果 upsert wrong_question。
 * 错 → 原子 upsert wrongCount+1、resolved=0，并联动建/重置 SM-2 复习卡片；
 * 错题重做答对 → 原子标记 resolved=1。
 * 由 {@link WrongBookStreamConsumer} 在 Redis Stream 消费线程上调用（独立事务）。
 */
@Service
public class WrongBookService {

    private static final Logger log = LoggerFactory.getLogger(WrongBookService.class);

    private final WrongQuestionRepository wrongQuestionRepository;
    private final ReviewService reviewService;

    public WrongBookService(WrongQuestionRepository wrongQuestionRepository, ReviewService reviewService) {
        this.wrongQuestionRepository = wrongQuestionRepository;
        this.reviewService = reviewService;
    }

    /**
     * 应用判分结果到错题本（并发安全）：
     * - 答错：原子 upsert wrongCount+1，依赖 MySQL ON DUPLICATE KEY UPDATE
     * - 答对：原子标记 resolved=1（仅当该题之前在错题本且未解决）
     *
     * 错题本变更触发个人统计缓存失效（wrongCount 字段受影响）
     */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_STUDY_STATS, key = "#userId")
    public void applyGradedAnswer(Long userId, Long questionId, boolean correct) {
        if (!correct) {
            wrongQuestionRepository.upsertWrongCount(userId, questionId, LocalDateTime.now());
            try {
                // 联动 SM-2：错题建卡/重置复习进度；失败仅记录日志，不阻断错题本主流程
                reviewService.ensureCard(userId, questionId);
            } catch (Exception e) {
                log.warn("SM-2 复习卡片建卡/重置失败（不阻断错题本）: userId={}, questionId={}",
                        userId, questionId, e);
            }
        } else {
            wrongQuestionRepository.markResolved(userId, questionId);
        }
    }
}
