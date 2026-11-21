package com.example.learning.assistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * RAG 问答日志：记录问题、改写关键词、命中片段与回答，供演示与检索调优。
 */
@Entity
@Table(name = "rag_qa_log", indexes = {
        @Index(name = "idx_qalog_user", columnList = "user_id, created_at"),
        @Index(name = "idx_qalog_session", columnList = "session_id, id")
})
@Getter
@Setter
public class RagQaLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    /** 所属会话（V5 之前的存量日志由迁移归入「早期对话」会话） */
    @Column(name = "session_id")
    private Long sessionId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    @Column(name = "rewritten_query", length = 500)
    private String rewrittenQuery;

    @Column(name = "hit_snippets_json", columnDefinition = "MEDIUMTEXT")
    private String hitSnippetsJson;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String answer;

    @Column(name = "model_label", length = 160)
    private String modelLabel;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
