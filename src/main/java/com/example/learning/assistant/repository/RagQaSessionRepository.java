package com.example.learning.assistant.repository;

import com.example.learning.assistant.entity.RagQaSession;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * AI 助教会话 Repository
 */
@Repository
public interface RagQaSessionRepository extends JpaRepository<RagQaSession, Long> {

    /** 会话列表：按最近活跃倒序 */
    List<RagQaSession> findByUserIdAndSubjectIdOrderByUpdatedAtDesc(Long userId, Long subjectId, Pageable pageable);
}
