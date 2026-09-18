package com.example.learning.security.audit;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SecurityOperationAuditRepository extends JpaRepository<SecurityOperationAudit, Long> {
    Optional<SecurityOperationAudit> findByApprovalReference(String approvalReference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from SecurityOperationAudit a where a.approvalReference = :approvalReference")
    Optional<SecurityOperationAudit> findByApprovalReferenceForUpdate(
            @Param("approvalReference") String approvalReference);
}
