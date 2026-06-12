package com.example.learning.document.repository;

import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.TaskStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 文档导入任务Repository
 */
@Repository
public interface DocumentImportTaskRepository extends JpaRepository<DocumentImportTask, Long> {

    /**
     * 根据状态查询任务列表
     */
    List<DocumentImportTask> findByStatus(TaskStatus status);

    /**
     * 根据学科ID查询任务列表
     */
    List<DocumentImportTask> findBySubjectIdOrderByCreatedAtDesc(Long subjectId);
}
