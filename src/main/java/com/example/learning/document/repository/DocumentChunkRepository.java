package com.example.learning.document.repository;

import com.example.learning.document.entity.DocumentChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 文档切片Repository
 */
@Repository
public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, Long> {

    /**
     * 根据任务ID查询所有切片
     */
    List<DocumentChunk> findByTaskIdOrderByChunkIndex(Long taskId);

    /**
     * 删除任务的所有切片（派生 DELETE 需要显式事务）
     */
    @Transactional
    void deleteByTaskId(Long taskId);
}
