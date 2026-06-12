package com.example.learning.study.service;

import com.example.learning.config.CacheConfig;
import com.example.learning.study.repository.WrongQuestionRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 错题本联动：根据判分结果 upsert wrong_question。
 * 错 → 原子 upsert wrongCount+1、resolved=0；错题重做答对 → 原子标记 resolved=1。
 * 由 {@link WrongBookStreamConsumer} 在 Redis Stream 消费线程上调用（独立事务）。
 */
@Service
public class WrongBookService {

    private final WrongQuestionRepository wrongQuestionRepository;

    public WrongBookService(WrongQuestionRepository wrongQuestionRepository) {
        this.wrongQuestionRepository = wrongQuestionRepository;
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
        } else {
            wrongQuestionRepository.markResolved(userId, questionId);
        }
    }
}
