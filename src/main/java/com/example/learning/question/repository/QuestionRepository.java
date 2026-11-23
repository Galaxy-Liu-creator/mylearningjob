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

    /** 套题题目：按稳定存储文件 ID 查启用题目，按 id 升序保证展示稳定 */
    List<Question> findByStatusAndSourceStoredFileIdOrderByIdAsc(Integer status, Long sourceStoredFileId);

    /** 套题题目数：统计某稳定存储文件 ID 下的启用题目数 */
    long countByStatusAndSourceStoredFileId(Integer status, Long sourceStoredFileId);

    /** 套题随机练习配置：按题型统计该套题内的启用题目数量。 */
    @Query("select q.type, count(q) from Question q where q.status = :status and q.sourceStoredFileId = :sourceStoredFileId group by q.type")
    List<Object[]> countGroupByTypeAndStatusAndSourceStoredFileId(@Param("status") Integer status,
                                                                  @Param("sourceStoredFileId") Long sourceStoredFileId);

    /** 学科维度过滤：取分类集合下全部题目 id（含软删，用于错题/记录回溯） */
    @Query("select q.id from Question q where q.categoryId in :categoryIds")
    List<Long> findIdsByCategoryIds(@Param("categoryIds") Collection<Long> categoryIds);

    /** 套题管理：删除套题时解除稳定来源关联（题目保留在分类题库） */
    @Modifying
    @Query("update Question q set q.sourceStoredFileId = null, q.sourceFileUrl = null where q.sourceStoredFileId = :storedFileId")
    int clearSourceStoredFile(@Param("storedFileId") Long storedFileId);

    /** 套题管理：删除套题时连同题目软删（status 0） */
    @Modifying
    @Query("update Question q set q.status = 0 where q.sourceStoredFileId = :storedFileId and q.status = 1")
    int softDeleteBySourceStoredFileId(@Param("storedFileId") Long storedFileId);

    /** 学科卡片与套题列表共用发布归属，不受自选分类或学科改名影响。 */
    @Query(value = """
            select count(*) from question q
            where q.status = 1 and exists (
                select 1 from document_import_task t
                where t.subject_id = :subjectId and t.import_type = 'QUESTION_BANK'
                  and t.status = 'PUBLISHED' and t.stored_file_id = q.source_stored_file_id
            )
            """, nativeQuery = true)
    long countPublishedBySubjectId(@Param("subjectId") Long subjectId);

    /** 与学习者套题列表一致，空套题不计入学科卡片。 */
    @Query(value = """
            select count(*) from document_import_task t
            where t.subject_id = :subjectId and t.import_type = 'QUESTION_BANK' and t.status = 'PUBLISHED'
              and exists (select 1 from question q where q.status = 1 and q.source_stored_file_id = t.stored_file_id)
            """, nativeQuery = true)
    long countPublishedSetsBySubjectId(@Param("subjectId") Long subjectId);

    @Query(value = """
            select distinct q.category_id from question q
            join document_import_task t on t.stored_file_id = q.source_stored_file_id
            where t.subject_id = :subjectId and t.import_type = 'QUESTION_BANK'
              and t.status = 'PUBLISHED' and q.status = 1
            """, nativeQuery = true)
    List<Long> findPublishedCategoryIdsBySubjectId(@Param("subjectId") Long subjectId);

    boolean existsBySourceStoredFileId(Long storedFileId);
}
