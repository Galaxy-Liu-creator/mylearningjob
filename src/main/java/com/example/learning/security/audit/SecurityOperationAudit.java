package com.example.learning.security.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "security_operation_audit",
        uniqueConstraints = @UniqueConstraint(name = "uk_security_operation_approval",
                columnNames = "approval_reference"))
@Getter
@Setter
public class SecurityOperationAudit {
    public static final String ADMIN_PASSWORD_RECOVERY = "ADMIN_PASSWORD_RECOVERY";
    public static final String STARTED = "STARTED";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "operation_type", nullable = false, length = 40)
    private String operationType;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "target_user_id")
    private Long targetUserId;

    @Column(name = "target_username", nullable = false, length = 50)
    private String targetUsername;

    @Column(name = "operator_identifier", nullable = false, length = 100)
    private String operatorIdentifier;

    @Column(name = "approval_reference", nullable = false, length = 100)
    private String approvalReference;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "error_category", length = 80)
    private String errorCategory;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
