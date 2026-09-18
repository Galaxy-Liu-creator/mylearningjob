package com.example.learning.security.recovery;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.security.session.SessionVersionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AdminRecoveryService {
    private final SecurityOperationAuditService auditService;
    private final AdminRecoveryTransactionService transactionService;
    private final SessionVersionService sessionVersionService;

    public void recover(AdminRecoveryRequest request, String password) {
        validate(request, password);
        auditService.start(request);
        try {
            sessionVersionService.assertCacheAvailable();
            transactionService.recover(request, password);
        } catch (RuntimeException exception) {
            auditService.fail(request.approvalReference(), category(exception));
            throw exception;
        }
    }

    private void validate(AdminRecoveryRequest request, String password) {
        if (request == null) throw new IllegalArgumentException("恢复参数不能为空");
        require(request.username(), 50, "目标用户名");
        require(request.operatorIdentifier(), 100, "操作者标识");
        require(request.approvalReference(), 100, "审批引用");
        require(request.reason(), 500, "恢复原因");
        if (password == null || password.isBlank()) throw new IllegalArgumentException("密码文件不能为空");
    }

    private void require(String value, int max, String label) {
        if (value == null || value.isBlank() || value.length() > max) {
            throw new IllegalArgumentException(label + "无效");
        }
    }

    private String category(RuntimeException exception) {
        if (exception instanceof BusinessException businessException) {
            return "BUSINESS_" + businessException.getErrorCode().name();
        }
        return exception.getClass().getSimpleName();
    }
}
