package com.example.learning.file.entity;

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
@Table(name = "stored_file", indexes = {
        @Index(name = "idx_stored_file_owner_created", columnList = "owner_user_id,created_at"),
        @Index(name = "idx_stored_file_status_expiry", columnList = "status,expires_at")
})
@Getter
@Setter
public class StoredFile {

    public enum Purpose { IMAGE, IMPORT_DOCUMENT, ASSISTANT_ATTACHMENT }

    public enum Status { QUARANTINED, SAFE, REJECTED, DELETED }

    /** 访问可见性与文件用途独立，图片默认仍为私有。 */
    public enum Visibility { PRIVATE, PUBLISHED_PUBLIC }

    /** 仅记录临时文件过期的业务原因，供清理审计使用。 */
    public enum ExpiryReason { TEMPORARY_IMPORT, TEMPORARY_ASSISTANT, LEGACY }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    /** 助教临时附件归属学科 ID（历史记录或非学科类文件可为空）。 */
    @Column(name = "subject_id")
    private Long subjectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private Purpose purpose;

    @Column(name = "original_name", nullable = false, length = 255)
    private String originalName;

    @Column(name = "storage_key", nullable = false, unique = true, length = 255)
    private String storageKey;

    @Column(name = "detected_media_type", nullable = false, length = 150)
    private String detectedMediaType;

    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Visibility visibility;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "expiry_reason", length = 40)
    private ExpiryReason expiryReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
        if (visibility == null) {
            visibility = Visibility.PRIVATE;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
