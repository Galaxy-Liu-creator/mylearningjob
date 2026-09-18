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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminRecoveryTransactionServiceTest {
    @Mock private UserRepository userRepository;
    @Mock private PasswordPolicyService passwordPolicyService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private AuthSessionService authSessionService;
    @Mock private SessionVersionService sessionVersionService;
    @Mock private SecurityOperationAuditRepository auditRepository;

    private AdminRecoveryTransactionService service;
    private AdminRecoveryRequest request;
    private SecurityOperationAudit audit;

    @BeforeEach
    void setUp() {
        service = new AdminRecoveryTransactionService(userRepository, passwordPolicyService, passwordEncoder,
                authSessionService, sessionVersionService, auditRepository);
        request = new AdminRecoveryRequest("admin", "on-call", "SEC-2026-001", "approved recovery");
        audit = new SecurityOperationAudit();
        audit.setStatus(SecurityOperationAudit.STARTED);
        audit.setApprovalReference(request.approvalReference());
    }

    @Test
    void recoversOnlyExistingEnabledAdminAndRevokesEverySession() {
        User user = admin();
        when(auditRepository.findByApprovalReferenceForUpdate(request.approvalReference()))
                .thenReturn(Optional.of(audit));
        when(userRepository.findByUsernameForUpdate("admin")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("Stronger#Password_2026")).thenReturn("BCRYPT");

        service.recover(request, "Stronger#Password_2026");

        verify(passwordPolicyService).validatePrivilegedPassword(
                "Stronger#Password_2026", "admin", "Administrator", "admin@example.test");
        assertEquals("BCRYPT", user.getPassword());
        assertTrue(user.getMustChangePassword());
        assertEquals(5L, user.getSessionVersion());
        verify(authSessionService).revokeAll(10L);
        verify(sessionVersionService).evictRequired(10L);
        assertEquals(SecurityOperationAudit.SUCCEEDED, audit.getStatus());
        assertEquals(10L, audit.getTargetUserId());
        assertTrue(audit.getCompletedAt() != null);
        verify(auditRepository).save(audit);
    }

    @Test
    void rejectsNonAdminWithoutChangingCredentialsOrSessions() {
        User user = admin();
        user.setRole("ROLE_REVIEWER");
        when(auditRepository.findByApprovalReferenceForUpdate(request.approvalReference()))
                .thenReturn(Optional.of(audit));
        when(userRepository.findByUsernameForUpdate("admin")).thenReturn(Optional.of(user));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.recover(request, "Stronger#Password_2026"));

        assertEquals(ErrorCode.FORBIDDEN, exception.getErrorCode());
        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordPolicyService, passwordEncoder, authSessionService, sessionVersionService);
    }

    @Test
    void redisEvictionFailurePropagatesInsteadOfReportingSuccess() {
        User user = admin();
        when(auditRepository.findByApprovalReferenceForUpdate(request.approvalReference()))
                .thenReturn(Optional.of(audit));
        when(userRepository.findByUsernameForUpdate("admin")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode(any())).thenReturn("BCRYPT");
        org.mockito.Mockito.doThrow(new IllegalStateException("redis unavailable"))
                .when(sessionVersionService).evictRequired(10L);

        assertThrows(IllegalStateException.class,
                () -> service.recover(request, "Stronger#Password_2026"));

        assertEquals(SecurityOperationAudit.STARTED, audit.getStatus());
        verify(auditRepository, never()).save(audit);
    }

    private User admin() {
        User user = new User();
        user.setId(10L);
        user.setUsername("admin");
        user.setNickname("Administrator");
        user.setEmail("admin@example.test");
        user.setPassword("OLD");
        user.setRole("ROLE_ADMIN");
        user.setStatus(1);
        user.setDeleted(0);
        user.setSessionVersion(4L);
        return user;
    }
}
