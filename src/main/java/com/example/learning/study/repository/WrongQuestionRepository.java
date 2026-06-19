package com.example.learning.study.repository;

import com.example.learning.study.entity.WrongQuestion;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;

public interface WrongQuestionRepository extends JpaRepository<WrongQuestion, Long> {

    Optional<WrongQuestion> findByUserIdAndQuestionId(Long userId, Long questionId);

    Page<WrongQuestion> findByUserId(Long userId, Pageable pageable);

    Page<WrongQuestion> findByUserIdAndResolved(Long userId, Integer resolved, Pageable pageable);

    /** 学科维度错题本：按 questionId 集合过滤 */
    Page<WrongQuestion> findByUserIdAndQuestionIdIn(Long userId, Collection<Long> questionIds, Pageable pageable);

    Page<WrongQuestion> findByUserIdAndResolvedAndQuestionIdIn(
            Long userId, Integer resolved, Collection<Long> questionIds, Pageable pageable);

    long countByUserIdAndResolved(Long userId, Integer resolved);

    @Modifying
    void deleteByUserIdAndQuestionId(Long userId, Long questionId);

    /**
     * 原子 upsert 错题记录（MySQL ON DUPLICATE KEY UPDATE）：
     * 答错 → wrongCount+1、resolved=0；不存在则插入 wrongCount=1。
     * 并发安全：依赖表上 (user_id, question_id) UNIQUE 约束。
     */
    @Modifying
    @Query(value = """
            INSERT INTO wrong_question (user_id, question_id, wrong_count, resolved, last_wrong_at)
            VALUES (:userId, :questionId, 1, 0, :now)
            ON DUPLICATE KEY UPDATE
                wrong_count = wrong_count + 1,
                resolved = 0,
                last_wrong_at = :now
            """, nativeQuery = true)
    void upsertWrongCount(@Param("userId") Long userId,
                          @Param("questionId") Long questionId,
                          @Param("now") LocalDateTime now);

    /**
     * 原子标记已解决（答对后调用，仅更新 resolved=0 的记录）
     */
    @Modifying
    @Query(value = """
            UPDATE wrong_question
            SET resolved = 1
            WHERE user_id = :userId AND question_id = :questionId AND resolved = 0
            """, nativeQuery = true)
    int markResolved(@Param("userId") Long userId, @Param("questionId") Long questionId);
}
