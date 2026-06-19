package com.example.learning.question.repository;

import com.example.learning.question.entity.AnswerRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * 答题记录 CRUD / 轻量查询（JPA）；复杂统计聚合已迁移至 MyBatis
 * （见 study/mapper/StudyStatsMapper、admin/mapper/AdminStatsMapper）。
 */
public interface AnswerRecordRepository extends JpaRepository<AnswerRecord, Long> {

    Page<AnswerRecord> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    /** 学科维度答题历史：按 questionId 集合过滤 */
    Page<AnswerRecord> findByUserIdAndQuestionIdInOrderByCreatedAtDesc(
            Long userId, Collection<Long> questionIds, Pageable pageable);

    /** 题目列表 answerCount：按题目批量聚合已答人次 */
    @Query("select r.questionId, count(r) from AnswerRecord r where r.questionId in :questionIds group by r.questionId")
    List<Object[]> countGroupByQuestionIds(@Param("questionIds") Collection<Long> questionIds);

    /** 管理端用户列表 answeredCount：按用户批量聚合 */
    @Query("select r.userId, count(r) from AnswerRecord r where r.userId in :userIds group by r.userId")
    List<Object[]> countGroupByUserIds(@Param("userIds") Collection<Long> userIds);
}
