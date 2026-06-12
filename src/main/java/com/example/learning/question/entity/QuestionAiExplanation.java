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
 * 题目AI解析缓存实体
 */
@Entity
@Table(name = "question_ai_explanation", indexes = {
        @Index(name = "idx_explanation_question", columnList = "question_id")
})
@Getter
@Setter
public class QuestionAiExplanation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "user_answer", length = 255)
    private String userAnswer;

    @Column(name = "correct_answer", length = 255)
    private String correctAnswer;

    /** AI生成的详细解析 */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String explanation;

    /** 使用的模型名称 */
    @Column(name = "model_name", length = 100)
    private String modelName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
