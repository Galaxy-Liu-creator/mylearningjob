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
 * 套题即 document_import_task（import_type=QUESTION_BANK 且 status=PUBLISHED），
 * 题目经 question.source_file_url = document_import_task.file_url 关联；
 * 匹配不到已发布套题的题目归为「散题」（分组结果中 task_id 为 NULL）。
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
