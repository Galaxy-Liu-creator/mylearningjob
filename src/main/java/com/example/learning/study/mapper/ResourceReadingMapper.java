package com.example.learning.study.mapper;

import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.study.dto.DailyResourceCountDTO;
import com.example.learning.study.dto.ResourceReadSummaryVO;
import com.example.learning.study.dto.ResourceReadTotalsDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 讲义阅读学习记录 MyBatis Mapper（SQL 见 mapper/ResourceReadingMapper.xml）
 */
@Mapper
public interface ResourceReadingMapper {

    /** 按（用户, 讲义, 自然日）原子幂等写入/累加阅读记录，并按需更新续读书签位置 */
    int upsertDailyRead(@Param("userId") Long userId,
                        @Param("resourceId") Long resourceId,
                        @Param("subjectId") Long subjectId,
                        @Param("studyDate") LocalDate studyDate,
                        @Param("deltaSeconds") int deltaSeconds,
                        @Param("lastBlockSort") int lastBlockSort,
                        @Param("currentBlockSort") int currentBlockSort,
                        @Param("scrollRatio") double scrollRatio,
                        @Param("completed") boolean completed,
                        @Param("preserveBookmark") boolean preserveBookmark,
                        @Param("totalBlocks") int totalBlocks,
                        @Param("viewIncrement") int viewIncrement);

    /** 查询某用户对某讲义最近一次离开时的书签位置 */
    ResourceVO.ReadingBookmarkVO selectLatestBookmark(@Param("userId") Long userId,
                                                      @Param("resourceId") Long resourceId);

    /** 累计去重已读讲义数、今日已读讲义数、累计阅读秒数 */
    ResourceReadTotalsDTO selectTotals(@Param("userId") Long userId,
                                       @Param("today") LocalDate today);

    /** 近 N 天有讲义阅读的自然日列表（用于与答题日期合并计算连续学习天数） */
    List<LocalDate> selectReadDates(@Param("userId") Long userId,
                                    @Param("fromDate") LocalDate fromDate);

    /** 给定开始日期后的每日去重讲义阅读份数 */
    List<DailyResourceCountDTO> selectDailyCounts(@Param("userId") Long userId,
                                                  @Param("fromDate") LocalDate fromDate);

    /** 按讲义聚合的分页阅读历史 */
    List<ResourceReadSummaryVO> selectReadSummaries(@Param("userId") Long userId,
                                                    @Param("subjectId") Long subjectId,
                                                    @Param("offset") int offset,
                                                    @Param("limit") int limit);

    /** 已读去重讲义总数（用于分页） */
    long countDistinctResources(@Param("userId") Long userId,
                                @Param("subjectId") Long subjectId);
}
