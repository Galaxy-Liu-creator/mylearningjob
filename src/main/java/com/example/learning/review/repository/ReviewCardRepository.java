package com.example.learning.review.repository;

import com.example.learning.review.entity.ReviewCard;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ReviewCardRepository extends JpaRepository<ReviewCard, Long> {

    Optional<ReviewCard> findByUserIdAndQuestionId(Long userId, Long questionId);

    /** 今日复习队列：到期日 <= 指定日期（含逾期），先到期先复习 */
    List<ReviewCard> findByUserIdAndDueDateLessThanEqualOrderByDueDateAscIdAsc(Long userId, LocalDate dueDate);

    /** 未来到期分布：按到期日聚合数量，行结构 [LocalDate dueDate, Long count] */
    @Query("""
            select r.dueDate, count(r)
            from ReviewCard r
            where r.userId = :userId and r.dueDate between :start and :end
            group by r.dueDate
            """)
    List<Object[]> countGroupByDueDateBetween(@Param("userId") Long userId,
                                              @Param("start") LocalDate start,
                                              @Param("end") LocalDate end);
}
