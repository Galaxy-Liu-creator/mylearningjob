package com.example.learning.question.repository;

import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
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

    /** 学科题库：按分类集合查启用题目（自身 + 子分类），按 id 升序保证展示稳定 */
    List<Question> findByStatusAndCategoryIdInOrderByIdAsc(Integer status, Collection<Long> categoryIds);

    /** 学科题库：统计分类集合下的启用题目数（供学科「题目数」统计） */
    long countByStatusAndCategoryIdIn(Integer status, Collection<Long> categoryIds);

    /** 套题题目：按来源文件 URL 查启用题目（同一 PDF 共享 sourceFileUrl），按 id 升序保证展示稳定 */
    List<Question> findByStatusAndSourceFileUrlOrderByIdAsc(Integer status, String sourceFileUrl);

    /** 套题题目数：统计某来源文件下的启用题目数 */
    long countByStatusAndSourceFileUrl(Integer status, String sourceFileUrl);

    /** 套题随机练习配置：按题型统计该套题内的启用题目数量。 */
    @Query("select q.type, count(q) from Question q where q.status = :status and q.sourceFileUrl = :sourceFileUrl group by q.type")
    List<Object[]> countGroupByTypeAndStatusAndSourceFileUrl(@Param("status") Integer status,
                                                             @Param("sourceFileUrl") String sourceFileUrl);

    /** 学科维度过滤：取分类集合下全部题目 id（含软删，用于错题/记录回溯） */
    @Query("select q.id from Question q where q.categoryId in :categoryIds")
    List<Long> findIdsByCategoryIds(@Param("categoryIds") Collection<Long> categoryIds);

    /** 套题管理：删除套题时解除题目关联（题目保留在分类题库） */
    @Modifying
    @Query("update Question q set q.sourceFileUrl = null where q.sourceFileUrl = :url")
    int clearSourceFileUrl(@Param("url") String url);

    /** 套题管理：删除套题时连同题目软删（status 0） */
    @Modifying
    @Query("update Question q set q.status = 0 where q.sourceFileUrl = :url and q.status = 1")
    int softDeleteBySourceFileUrl(@Param("url") String url);

    boolean existsBySourceStoredFileId(Long storedFileId);
}
