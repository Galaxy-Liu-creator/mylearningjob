package com.example.learning.question.entity;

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
 * 答题记录。
 */
@Entity
@Table(name = "answer_record", indexes = {
        @Index(name = "idx_record_user_created", columnList = "user_id, created_at"),
        @Index(name = "idx_record_question", columnList = "question_id")
})
@Getter
@Setter
public class AnswerRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "user_answer", columnDefinition = "TEXT")
    private String userAnswer;

    /** true 对 / false 错 / null 大题待自评 */
    @Column(name = "is_correct")
    private Boolean correct;

    /** 耗时（秒，可选） */
    @Column(name = "time_spent")
    private Integer timeSpent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
