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
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 公开文件状态变化的不可变审计记录。 */
@Entity
@Table(name = "stored_file_publication_audit", indexes = {
        @Index(name = "idx_file_publication_file_created", columnList = "stored_file_id,created_at"),
        @Index(name = "idx_file_publication_actor_created", columnList = "actor_user_id,created_at")
})
@Getter
@Setter
public class StoredFilePublicationAudit {

    public enum Action { PUBLISH, REVOKE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stored_file_id", nullable = false)
    private Long storedFileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Action action;

    @Column(name = "actor_user_id", nullable = false)
    private Long actorUserId;

    @Column(name = "reference_type", nullable = false, length = 80)
    private String referenceType;

    @Column(name = "reference_id", nullable = false)
    private Long referenceId;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
