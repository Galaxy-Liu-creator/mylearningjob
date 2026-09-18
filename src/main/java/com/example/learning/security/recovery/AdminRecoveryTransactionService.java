package com.example.learning.security.recovery;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.audit.SecurityOperationAudit;
import com.example.learning.security.audit.SecurityOperationAuditRepository;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AdminRecoveryTransactionService {
    private final UserRepository userRepository;
    private final PasswordPolicyService passwordPolicyService;
    private final PasswordEncoder passwordEncoder;
    private final AuthSessionService authSessionService;
    private final SessionVersionService sessionVersionService;
    private final SecurityOperationAuditRepository auditRepository;

    @Transactional
    public void recover(AdminRecoveryRequest request, String password) {
        SecurityOperationAudit audit = auditRepository
                .findByApprovalReferenceForUpdate(request.approvalReference())
                .orElseThrow(() -> new IllegalStateException("管理员恢复审计记录缺失"));
        if (!SecurityOperationAudit.STARTED.equals(audit.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "审批引用已被使用");
        }

        User user = userRepository.findByUsernameForUpdate(request.username())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "目标管理员不存在"));
        if (!"ROLE_ADMIN".equals(user.getRole())
                || !Integer.valueOf(1).equals(user.getStatus())
                || Integer.valueOf(1).equals(user.getDeleted())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "目标必须是启用且未删除的管理员");
        }

        passwordPolicyService.validatePrivilegedPassword(
                password, user.getUsername(), user.getNickname(), user.getEmail());
        user.setPassword(passwordEncoder.encode(password));
        user.setMustChangePassword(true);
        user.setSessionVersion(version(user) + 1);
        userRepository.save(user);
        authSessionService.revokeAll(user.getId());

        // Redis 删除失败必须使数据库事务回滚；缓存删除成功而数据库回滚只会造成安全的 cache miss。
        sessionVersionService.evictRequired(user.getId());

        audit.setTargetUserId(user.getId());
        audit.setStatus(SecurityOperationAudit.SUCCEEDED);
        audit.setCompletedAt(LocalDateTime.now());
        auditRepository.save(audit);
    }

    private long version(User user) {
        return user.getSessionVersion() == null ? 0L : user.getSessionVersion();
    }
}
