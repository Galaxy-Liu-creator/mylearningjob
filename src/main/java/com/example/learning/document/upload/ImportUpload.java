package com.example.learning.document.upload;

import com.example.learning.document.entity.ImportType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "import_upload")
@Getter @Setter
public class ImportUpload {
    public enum Status { UPLOADING, VERIFYING, QUEUED, RUNNING, DONE, FAILED, LEGACY }
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name="owner_user_id", nullable=false) private Long ownerUserId;
    @Column(name="request_id", nullable=false, length=64) private String requestId;
    @Column(name="request_fingerprint", length=64) private String requestFingerprint;
    @Column(name="file_name", nullable=false, length=255) private String fileName;
    @Column(name="size_bytes", nullable=false) private long sizeBytes;
    @Enumerated(EnumType.STRING) @Column(name="import_type", nullable=false, length=30) private ImportType importType;
    @Column(name="subject_id") private Long subjectId;
    @Column(name="subject_application_id") private Long subjectApplicationId;
    @Column(name="requested_subject_name", length=50) private String requestedSubjectName;
    @Column(name="requested_category_name", length=50) private String requestedCategoryName;
    @Column(name="category_id") private Long categoryId;
    @Column(name="task_id") private Long taskId;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=20) private Status status;
    @Column(name="error_message", columnDefinition="TEXT") private String errorMessage;
    @Column(name="failure_stage", length=30) private String failureStage;
    @Column(name="lease_owner", length=36) private String leaseOwner;
    @Column(name="lease_until") private LocalDateTime leaseUntil;
    @Version private Long version=0L;
    @Column(name="created_at",nullable=false) private LocalDateTime createdAt;
    @Column(name="updated_at",nullable=false) private LocalDateTime updatedAt;
    @PrePersist void create() { createdAt=LocalDateTime.now(); updatedAt=createdAt; }
    @PreUpdate void update() { updatedAt=LocalDateTime.now(); }
}
