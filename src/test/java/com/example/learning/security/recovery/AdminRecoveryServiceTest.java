package com.example.learning.security.recovery;

import com.example.learning.security.session.SessionVersionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AdminRecoveryServiceTest {
    @Mock private SecurityOperationAuditService auditService;
    @Mock private AdminRecoveryTransactionService transactionService;
    @Mock private SessionVersionService sessionVersionService;

    private AdminRecoveryService service;
    private AdminRecoveryRequest request;

    @BeforeEach
    void setUp() {
        service = new AdminRecoveryService(auditService, transactionService, sessionVersionService);
        request = new AdminRecoveryRequest("admin", "on-call", "SEC-2026-001", "approved recovery");
    }

    @Test
    void startsAuditThenPreflightsRedisThenRunsTransaction() {
        service.recover(request, "Stronger#Password_2026");

        InOrder order = inOrder(auditService, sessionVersionService, transactionService);
        order.verify(auditService).start(request);
        order.verify(sessionVersionService).assertCacheAvailable();
        order.verify(transactionService).recover(request, "Stronger#Password_2026");
        verify(auditService, never()).fail(request.approvalReference(), "UNKNOWN");
    }

    @Test
    void redisPreflightFailureIsAuditedAndFailsClosed() {
        doThrow(new IllegalStateException("redis refused"))
                .when(sessionVersionService).assertCacheAvailable();

        assertThrows(IllegalStateException.class,
                () -> service.recover(request, "Stronger#Password_2026"));

        verify(auditService).start(request);
        verify(auditService).fail(request.approvalReference(), "IllegalStateException");
        verify(transactionService, never()).recover(request, "Stronger#Password_2026");
    }

    @Test
    void duplicateApprovalFailureDoesNotTouchRedisOrCredentials() {
        doThrow(new IllegalStateException("duplicate approval")).when(auditService).start(request);

        assertThrows(IllegalStateException.class,
                () -> service.recover(request, "Stronger#Password_2026"));

        verify(sessionVersionService, never()).assertCacheAvailable();
        verify(transactionService, never()).recover(request, "Stronger#Password_2026");
    }
}
