package com.example.learning.document.repository;

import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 文档导入任务Repository
 */
@Repository
public interface DocumentImportTaskRepository extends JpaRepository<DocumentImportTask, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<DocumentImportTask> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from DocumentImportTask t where t.id = :id")
    Optional<DocumentImportTask> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    /**
     * 根据状态查询任务列表
     */
    List<DocumentImportTask> findByStatus(TaskStatus status);

    /**
     * 根据学科ID查询任务列表
     */
    List<DocumentImportTask> findBySubjectIdAndStatusNotOrderByCreatedAtDesc(Long subjectId, TaskStatus excludedStatus);

    List<DocumentImportTask> findBySubjectIdAndOwnerUserIdAndStatusNotOrderByCreatedAtDesc(
            Long subjectId, Long ownerUserId, TaskStatus excludedStatus);

    /** 套题列表：某学科下已发布的题库导入任务（一个任务=一套题），按创建时间倒序 */
    List<DocumentImportTask> findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
            Long subjectId, ImportType importType, TaskStatus status);

    /** admin 套题选择器：全部已发布题库导入任务 */
    List<DocumentImportTask> findByImportTypeAndStatusOrderByCreatedAtDesc(
            ImportType importType, TaskStatus status);

    Optional<DocumentImportTask> findFirstByStoredFileId(Long storedFileId);

    boolean existsByStoredFileId(Long storedFileId);

    boolean existsByCategoryIdAndImportTypeAndStatus(Long categoryId, ImportType importType, TaskStatus status);
}
