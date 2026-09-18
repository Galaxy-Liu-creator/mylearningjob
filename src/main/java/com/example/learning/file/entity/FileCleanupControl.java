package com.example.learning.file.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 单行运行时控制，停用后清理器在下一项删除前立即停止。 */
@Entity
@Table(name = "file_cleanup_control")
@Getter
@Setter
public class FileCleanupControl {

    public static final byte SINGLETON_ID = 1;

    @Id
    private Byte id = SINGLETON_ID;

    @Column(nullable = false)
    private Boolean enabled = true;

    @Column(name = "updated_by_user_id")
    private Long updatedByUserId;

    @Column(length = 500)
    private String reason;

    @Column(name = "lease_owner", length = 100)
    private String leaseOwner;

    @Column(name = "lease_expires_at")
    private LocalDateTime leaseExpiresAt;

    @Column(name = "lease_heartbeat_at")
    private LocalDateTime leaseHeartbeatAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = LocalDateTime.now();
    }
}
