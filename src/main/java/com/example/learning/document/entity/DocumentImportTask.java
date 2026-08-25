package com.example.learning.document.entity;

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
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 文档导入任务实体
 */
@Entity
@Table(name = "document_import_task", indexes = {
        @Index(name = "idx_task_status", columnList = "status"),
        @Index(name = "idx_task_subject", columnList = "subject_id")
})
@Getter
@Setter
public class DocumentImportTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    @Column(name = "reviewer_user_id")
    private Long reviewerUserId;

    @Column(name = "stored_file_id")
    private Long storedFileId;

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "file_url", length = 500)
    private String fileUrl;

    /**
     * 题库兼容关联键。新任务使用稳定的 stored-file 标识，旧任务保留历史字符串直到第二期迁移。
     */
    @Transient
    public String getQuestionSourceKey() {
        return storedFileId == null ? fileUrl : "stored-file:" + storedFileId;
    }

    @Column(name = "file_type", length = 50)
    private String fileType;

    @Enumerated(EnumType.STRING)
    @Column(name = "import_type", nullable = false, length = 30)
    private ImportType importType;

    @Column(name = "subject_id")
    private Long subjectId;

    @Column(name = "category_id")
    private Long categoryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TaskStatus status;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    /** 提取的原始文本 */
    @Column(name = "extracted_text", columnDefinition = "LONGTEXT")
    private String extractedText;

    /** AI抽取的结构化结果JSON */
    @Column(name = "ai_result", columnDefinition = "LONGTEXT")
    private String aiResult;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
        if (this.status == null) {
            this.status = TaskStatus.UPLOADED;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
