package com.example.learning.resource.entity;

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
 * 学习资源引用的受控图片资产（用于发布态鉴权与文件清理防误删）。
 */
@Entity
@Table(name = "learning_resource_asset",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_resource_asset", columnNames = {"resource_id", "stored_file_id"})
        },
        indexes = {
                @Index(name = "idx_resource_asset_resource", columnList = "resource_id"),
                @Index(name = "idx_resource_asset_stored_file", columnList = "stored_file_id")
        })
@Getter
@Setter
public class LearningResourceAsset {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resource_id", nullable = false)
    private Long resourceId;

    @Column(name = "stored_file_id", nullable = false)
    private Long storedFileId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
