package com.example.learning.review.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * SM-2 复习卡片：每 (user, question) 一张，记录易记因子/间隔/到期日。
 */
@Entity
@Table(name = "review_card",
        uniqueConstraints = @UniqueConstraint(name = "uk_review_user_question",
                columnNames = {"user_id", "question_id"}),
        indexes = @Index(name = "idx_review_user_due", columnList = "user_id, due_date"))
@Getter
@Setter
public class ReviewCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    /** 易记因子 EF，初始 2.50，下限 1.30 */
    @Column(name = "ease_factor", nullable = false, precision = 4, scale = 2)
    private BigDecimal easeFactor;

    /** 当前复习间隔（天） */
    @Column(name = "interval_days", nullable = false)
    private Integer intervalDays;

    /** 连续答对次数（低分评分后重置为 0） */
    @Column(nullable = false)
    private Integer repetition;

    /** 下次到期日（<= 今天 即进入今日复习队列） */
    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "last_reviewed_at")
    private LocalDateTime lastReviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
