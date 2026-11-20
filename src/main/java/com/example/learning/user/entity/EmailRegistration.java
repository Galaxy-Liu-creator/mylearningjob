package com.example.learning.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** Committed with the user: durable request deduplication and one-use challenge. */
@Entity
@Table(name = "email_registration")
@Getter
@Setter
public class EmailRegistration implements org.springframework.data.domain.Persistable<String> {
    @jakarta.persistence.Transient
    private boolean fresh = true;

    @Override
    public String getId() { return requestId; }

    @Override
    public boolean isNew() { return fresh; }

    @jakarta.persistence.PostLoad
    @jakarta.persistence.PostPersist
    void persisted() { fresh = false; }
    @Id
    @Column(name = "request_id", length = 36)
    private String requestId;
    @Column(name = "verification_id", nullable = false, unique = true, length = 36)
    private String verificationId;
    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;
    @Column(nullable = false, length = 100)
    private String email;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
