package com.example.learning.question.repository;

import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long>, JpaSpecificationExecutor<Question> {

    /** 随机抽题：只查 id 列表（无分类条件） */
    @Query("select q.id from Question q where q.status = 1 and q.type in :types")
    List<Long> findIdsByTypes(@Param("types") Collection<QuestionType> types);

    /** 随机抽题：只查 id 列表（按分类集合过滤） */
    @Query("select q.id from Question q where q.status = 1 and q.type in :types and q.categoryId in :categoryIds")
    List<Long> findIdsByTypesAndCategories(@Param("types") Collection<QuestionType> types,
                                           @Param("categoryIds") Collection<Long> categoryIds);

    /** 分类树题数：按分类聚合启用题目数 */
    @Query("select q.categoryId, count(q) from Question q where q.status = 1 group by q.categoryId")
    List<Object[]> countGroupByCategory();

    long countByCategoryId(Long categoryId);
}
