package com.example.learning.question.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "question", indexes = {
        @Index(name = "idx_question_category_type", columnList = "category_id, type")
})
@Getter
@Setter
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private QuestionType type;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /** 客观题答案：A / A,C / T；大题为 NULL */
    @Column(length = 255)
    private String answer;

    @Column(name = "reference_answer", columnDefinition = "TEXT")
    private String referenceAnswer;

    @Column(columnDefinition = "TEXT")
    private String analysis;

    /** 1~5 */
    @Column(nullable = false)
    private Integer difficulty;

    /** 知识点标签JSON数组 */
    @Column(name = "knowledge_points", columnDefinition = "TEXT")
    private String knowledgePoints;

    /** 来源文件URL */
    @Column(name = "source_file_url", length = 500)
    private String sourceFileUrl;

    /** 新文件存储模型的来源文件标识；旧 sourceFileUrl 仍在兼容期保留。 */
    @Column(name = "source_stored_file_id")
    private Long sourceStoredFileId;

    /** 来源页码 */
    @Column(name = "source_page")
    private Integer sourcePage;

    /** 1 启用 0 禁用（软删） */
    @Column(nullable = false)
    private Integer status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
