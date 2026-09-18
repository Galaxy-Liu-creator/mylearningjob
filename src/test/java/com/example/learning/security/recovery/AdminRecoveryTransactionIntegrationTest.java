package com.example.learning.security.recovery;

import com.example.learning.security.audit.SecurityOperationAudit;
import com.example.learning.security.audit.SecurityOperationAuditRepository;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestDataNames;
import com.example.learning.support.TestPrincipals;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false",
        "management.health.mail.enabled=false"
})
class AdminRecoveryTransactionIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    private static final String NEW_PASSWORD = "NorthStar#River_2026&Oak";

    @Autowired private AdminRecoveryService recoveryService;
    @Autowired private UserRepository userRepository;
    @Autowired private AuthSessionService authSessionService;
    @Autowired private SecurityOperationAuditRepository auditRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @MockitoBean private SessionVersionService sessionVersionService;

    @Test
    void successfulRecoveryAtomicallyChangesPasswordRevokesSessionsAndCompletesAudit() {
        User admin = admin("recovery-success");
        String approval = "SEC-RECOVERY-SUCCESS-" + admin.getId();
        authSessionService.createWithSid("old-session-" + admin.getId(), admin.getId(), "old-refresh",
                Duration.ofDays(1), "127.0.0.1", "integration-test");

        recoveryService.recover(request(admin, approval), NEW_PASSWORD);

        User recovered = userRepository.findById(admin.getId()).orElseThrow();
        assertTrue(passwordEncoder.matches(NEW_PASSWORD, recovered.getPassword()));
        assertTrue(recovered.getMustChangePassword());
        assertEquals(1L, recovered.getSessionVersion());
        assertEquals(false, authSessionService.isActive("old-session-" + admin.getId(), admin.getId()));
        SecurityOperationAudit audit = auditRepository.findByApprovalReference(approval).orElseThrow();
        assertEquals(SecurityOperationAudit.SUCCEEDED, audit.getStatus());
        verify(sessionVersionService).assertCacheAvailable();
        verify(sessionVersionService).evictRequired(admin.getId());
    }

    @Test
    void redisEvictionFailureRollsBackPasswordSessionAndVersionThenMarksAuditFailed() {
        User admin = admin("recovery-rollback");
        String approval = "SEC-RECOVERY-ROLLBACK-" + admin.getId();
        String sid = "old-session-" + admin.getId();
        authSessionService.createWithSid(sid, admin.getId(), "old-refresh",
                Duration.ofDays(1), "127.0.0.1", "integration-test");
        doThrow(new IllegalStateException("redis unavailable"))
                .when(sessionVersionService).evictRequired(admin.getId());

        assertThrows(IllegalStateException.class,
                () -> recoveryService.recover(request(admin, approval), NEW_PASSWORD));

        User unchanged = userRepository.findById(admin.getId()).orElseThrow();
        assertEquals(admin.getPassword(), unchanged.getPassword());
        assertEquals(0L, unchanged.getSessionVersion());
        assertTrue(authSessionService.isActive(sid, admin.getId()));
        SecurityOperationAudit audit = auditRepository.findByApprovalReference(approval).orElseThrow();
        assertEquals(SecurityOperationAudit.FAILED, audit.getStatus());
        assertEquals("IllegalStateException", audit.getErrorCategory());
    }

    private User admin(String prefix) {
        User user = TestPrincipals.persistedUser(TestDataNames.username(prefix), "ROLE_ADMIN");
        user.setPassword(passwordEncoder.encode("Old9#qV2_nR7&xT4"));
        user.setSessionVersion(0L);
        return userRepository.saveAndFlush(user);
    }

    private AdminRecoveryRequest request(User admin, String approval) {
        return new AdminRecoveryRequest(admin.getUsername(), "security-oncall", approval,
                "approved integration recovery");
    }
}
