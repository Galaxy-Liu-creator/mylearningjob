package com.example.learning.study.mapper;

import com.example.learning.study.dto.RecordSetGroupVO;
import com.example.learning.study.dto.WrongSetGroupVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 学习记录 / 错题本「按套题分组」聚合查询（MyBatis）。
 * <p>
 * 套题即 document_import_task（import_type=QUESTION_BANK 且 status=PUBLISHED）。
 * 题目主要经 question.source_stored_file_id = document_import_task.stored_file_id 关联；
 * V11 之前的历史数据两侧 stored_file_id 均为空，另经 file_url = source_file_url 兼容关联
 * （DATA-002 兼容分支，有明确停用条件，见 mapper/StudySetMapper.xml）。
 * 两个分支互斥，不会重复计数。
 * 一个来源对应多个已发布任务、以及既无 stored_file_id 又无可匹配 URL 的题目，
 * 归为「散题」（分组结果中 task_id 为 NULL）。
 * SQL 见 mapper/StudySetMapper.xml。
 */
@Mapper
public interface StudySetMapper {

    /** 答题记录按套题分组汇总（categoryIds 非空时按学科维度过滤） */
    List<RecordSetGroupVO> selectRecordSets(@Param("userId") Long userId,
                                            @Param("categoryIds") Collection<Long> categoryIds);

    /** 错题按套题分组汇总（resolved 可空、categoryIds 可空） */
    List<WrongSetGroupVO> selectWrongSets(@Param("userId") Long userId,
                                          @Param("resolved") Integer resolved,
                                          @Param("categoryIds") Collection<Long> categoryIds);

    /** 散题的题目 id 集合（有答题记录、但不属于任何已发布套题） */
    List<Long> selectRecordUngroupedQuestionIds(@Param("userId") Long userId,
                                                @Param("categoryIds") Collection<Long> categoryIds);

    /** 散题的题目 id 集合（有错题记录、但不属于任何已发布套题） */
    List<Long> selectWrongUngroupedQuestionIds(@Param("userId") Long userId,
                                               @Param("categoryIds") Collection<Long> categoryIds);
}
