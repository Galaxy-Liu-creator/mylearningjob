package com.example.learning.subject.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity @Table(name = "subject_application") @Getter @Setter
public class SubjectApplication {
    public enum Status { PENDING, APPROVED, REJECTED }
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "owner_user_id", nullable = false) private Long ownerUserId;
    @Column(nullable = false, length = 50) private String name;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status;
    @Column(name = "subject_id") private Long subjectId;
    @Column(name = "reviewer_user_id") private Long reviewerUserId;
    @Column(length = 500) private String reason;
    @Column(name = "reviewed_at") private LocalDateTime reviewedAt;
    @Version private Long version = 0L;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false) private LocalDateTime updatedAt;
    @PrePersist void create() { createdAt = LocalDateTime.now(); updatedAt = createdAt; }
    @PreUpdate void update() { updatedAt = LocalDateTime.now(); }
}
