package com.example.learning.assistant.repository;

import com.example.learning.assistant.entity.RagQaLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * RAG 问答日志 Repository
 */
@Repository
public interface RagQaLogRepository extends JpaRepository<RagQaLog, Long> {

    /** 会话内最近消息：按 id 倒序取前 N 条，调用方反转为时间正序 */
    List<RagQaLog> findBySessionIdOrderByIdDesc(Long sessionId, Pageable pageable);

    /** 会话是否已有消息（用于失败提问后清理空会话） */
    boolean existsBySessionId(Long sessionId);

    /** 删除会话时级联清理其消息（JPQL 批量删除，避免逐实体加载后逐行 DELETE） */
    @Modifying
    @Query("delete from RagQaLog l where l.sessionId = :sessionId")
    void deleteBySessionId(@Param("sessionId") Long sessionId);
}
