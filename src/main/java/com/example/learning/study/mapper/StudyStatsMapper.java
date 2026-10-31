package com.example.learning.study.mapper;

import com.example.learning.study.dto.StudyStatsVO;
import com.example.learning.study.dto.StudyTotalsDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 个人学习统计聚合查询（MyBatis）：复杂聚合 SQL 从 JPA 迁出，SQL 见 mapper/StudyStatsMapper.xml。
 */
@Mapper
public interface StudyStatsMapper {

    /** 总答题 / 总正确 / 今日答题：单趟扫描聚合 */
    StudyTotalsDTO selectTotals(@Param("userId") Long userId,
                                @Param("todayStart") LocalDateTime todayStart);

    /** streakDays：近 N 天去重答题日期 */
    List<LocalDate> selectAnswerDates(@Param("userId") Long userId,
                                      @Param("from") LocalDateTime from);

    /** 给定开始日期后的每日刷题量与正确数（缺失日期 Java 端补 0） */
    List<StudyStatsVO.DailyStat> selectDailyStats(@Param("userId") Long userId,
                                                  @Param("from") LocalDateTime from);
}
