package com.example.learning.assistant.repository;

import com.example.learning.assistant.entity.RagQaLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * RAG 问答日志 Repository
 */
@Repository
public interface RagQaLogRepository extends JpaRepository<RagQaLog, Long> {
}
