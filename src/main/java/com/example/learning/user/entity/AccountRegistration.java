package com.example.learning.user.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "account_registration")
@Getter
@Setter
public class AccountRegistration implements org.springframework.data.domain.Persistable<String> {
    @Transient private boolean fresh = true;
    @Override public String getId() { return requestId; }
    @Override public boolean isNew() { return fresh; }
    @PostLoad @PostPersist void persisted() { fresh = false; }
    @Id @Column(name = "request_id", length = 36) private String requestId;
    @Column(name = "challenge_id", nullable = false, unique = true, length = 36) private String challengeId;
    @Column(name = "user_id", nullable = false, unique = true) private Long userId;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
}
