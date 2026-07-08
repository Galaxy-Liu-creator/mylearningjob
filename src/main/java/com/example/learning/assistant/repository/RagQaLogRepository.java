package com.example.learning.assistant.repository;

import com.example.learning.assistant.entity.RagQaLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * RAG 问答日志 Repository
 */
@Repository
public interface RagQaLogRepository extends JpaRepository<RagQaLog, Long> {

    /** 会话内消息：按时间正序（id 递增） */
    List<RagQaLog> findBySessionIdOrderByIdAsc(Long sessionId);

    /** 删除会话时级联清理其消息 */
    @Modifying
    void deleteBySessionId(Long sessionId);
}
