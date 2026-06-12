package com.example.learning.admin.mapper;

import com.example.learning.admin.dto.DateCountDTO;
import com.example.learning.admin.dto.TopWrongRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理端统计聚合查询（MyBatis）：SQL 见 mapper/AdminStatsMapper.xml。
 * overview 的各 count 为独立方法，便于在 statsExecutor 上并行执行。
 */
@Mapper
public interface AdminStatsMapper {

    long countUsers();

    long countQuestions();

    /** 今日活跃用户数（去重） */
    long countActiveUsersSince(@Param("from") LocalDateTime from);

    /** 今日答题数 */
    long countAnswersSince(@Param("from") LocalDateTime from);

    long countAllAnswers();

    long countCorrectAnswers();

    /** 注册趋势：按日聚合 */
    List<DateCountDTO> countRegistrationsByDate(@Param("from") LocalDateTime from);

    /** 答题趋势：按日聚合 */
    List<DateCountDTO> countAnswersByDate(@Param("from") LocalDateTime from);

    /** 高频错题排行：错误次数 + 总作答次数（仅统计已判分记录） */
    List<TopWrongRowDTO> selectTopWrong(@Param("limit") int limit);
}
