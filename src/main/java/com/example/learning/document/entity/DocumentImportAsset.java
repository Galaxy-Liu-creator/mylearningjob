package com.example.learning.document.entity;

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

import java.time.LocalDateTime;

/**
 * 导入任务解析阶段从原始文档中提取出的受控图片资产。
 */
@Entity
@Table(name = "document_import_asset",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_import_asset_task_key", columnNames = {"task_id", "asset_key"})
        },
        indexes = {
                @Index(name = "idx_import_asset_task", columnList = "task_id"),
                @Index(name = "idx_import_asset_stored_file", columnList = "stored_file_id")
        })
@Getter
@Setter
public class DocumentImportAsset {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "asset_key", nullable = false, length = 40)
    private String assetKey;

    @Column(name = "stored_file_id", nullable = false)
    private Long storedFileId;

    @Column(name = "page_no")
    private Integer pageNo;

    private Integer width;

    private Integer height;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
