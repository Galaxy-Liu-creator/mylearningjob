package com.example.learning.ai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_ai_preference")
@Getter
@Setter
public class UserAiPreference {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "active_provider_id")
    private Long activeProviderId;

    @Column(name = "active_model", length = 120)
    private String activeModel;

    @Column(name = "reasoning_effort", nullable = false, length = 16)
    private String reasoningEffort = "high";

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        if (this.reasoningEffort == null || this.reasoningEffort.isBlank()) {
            this.reasoningEffort = "high";
        }
        this.updatedAt = LocalDateTime.now();
    }
}
