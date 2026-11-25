package com.example.learning.assistant.repository;

import com.example.learning.assistant.entity.RagQaSession;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 助教会话 Repository
 */
@Repository
public interface RagQaSessionRepository extends JpaRepository<RagQaSession, Long> {

    /** 会话列表：按最近活跃倒序 */
    List<RagQaSession> findByUserIdAndSubjectIdOrderByUpdatedAtDesc(Long userId, Long subjectId, Pageable pageable);

    /**
     * 仅刷新活跃时间。回答流式生成期间用户可能重命名会话，
     * 若整实体回存会用流开始前的旧标题覆盖新名，故只碰 updated_at。
     */
    @Transactional
    @Modifying
    @Query("update RagQaSession s set s.updatedAt = :now where s.id = :id")
    void touch(@Param("id") Long id, @Param("now") LocalDateTime now);

    /**
     * 条件更新会话标题：仅当当前标题仍为系统初始占位标题时才写入 AI 生成的概括标题，
     * 防止在并发或延迟完成场景下覆盖用户已手动重命名的标题。
     */
    @Transactional
    @Modifying
    @Query("update RagQaSession s set s.title = :newTitle where s.id = :id and s.title = :expectedTitle")
    int updateTitleIfMatches(@Param("id") Long id,
                             @Param("expectedTitle") String expectedTitle,
                             @Param("newTitle") String newTitle);
}
