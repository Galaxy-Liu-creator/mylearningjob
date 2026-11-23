package com.example.learning.resource.entity;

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
 * 学习资源知识板块实体
 */
@Entity
@Table(name = "learning_resource_block", indexes = {
        @Index(name = "idx_block_resource", columnList = "resource_id")
})
@Getter
@Setter
public class LearningResourceBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resource_id", nullable = false)
    private Long resourceId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String summary;

    /** 详尽原理解析（Markdown） */
    @Column(name = "content_markdown", columnDefinition = "MEDIUMTEXT")
    private String contentMarkdown;

    /** 关键知识点JSON数组 */
    @Column(name = "key_points_json", columnDefinition = "TEXT")
    private String keyPointsJson;

    /** 示例JSON数组 */
    @Column(name = "examples_json", columnDefinition = "TEXT")
    private String examplesJson;

    /** 典型例题JSON数组 */
    @Column(name = "worked_examples_json", columnDefinition = "MEDIUMTEXT")
    private String workedExamplesJson;

    /** 关联配图JSON数组 */
    @Column(name = "images_json", columnDefinition = "TEXT")
    private String imagesJson;

    /** 排序序号 */
    @Column(nullable = false)
    private Integer sort;

    /** 页码范围，如 "1-3" */
    @Column(name = "page_range", length = 50)
    private String pageRange;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.sort == null) {
            this.sort = 0;
        }
    }
}
