package com.example.learning.security.recovery;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.audit.SecurityOperationAudit;
import com.example.learning.security.audit.SecurityOperationAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class SecurityOperationAuditService {
    private final SecurityOperationAuditRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void start(AdminRecoveryRequest request) {
        SecurityOperationAudit audit = new SecurityOperationAudit();
        audit.setOperationType(SecurityOperationAudit.ADMIN_PASSWORD_RECOVERY);
        audit.setStatus(SecurityOperationAudit.STARTED);
        audit.setTargetUsername(request.username());
        audit.setOperatorIdentifier(request.operatorIdentifier());
        audit.setApprovalReference(request.approvalReference());
        audit.setReason(request.reason());
        audit.setStartedAt(LocalDateTime.now());
        try {
            repository.saveAndFlush(audit);
        } catch (DataIntegrityViolationException exception) {
            throw new BusinessException(ErrorCode.CONFLICT, "审批引用已被使用");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(String approvalReference, String errorCategory) {
        SecurityOperationAudit audit = repository.findByApprovalReferenceForUpdate(approvalReference)
                .orElseThrow(() -> new IllegalStateException("管理员恢复审计记录缺失"));
        if (!SecurityOperationAudit.STARTED.equals(audit.getStatus())) {
            return;
        }
        audit.setStatus(SecurityOperationAudit.FAILED);
        audit.setErrorCategory(normalizeErrorCategory(errorCategory));
        audit.setCompletedAt(LocalDateTime.now());
        repository.save(audit);
    }

    private String normalizeErrorCategory(String value) {
        if (value == null || value.isBlank()) return "UNKNOWN";
        return value.length() <= 80 ? value : "INTERNAL_ERROR_CATEGORY_LENGTH";
    }
}
