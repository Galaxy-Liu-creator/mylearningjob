package com.example.learning.security.session;

import com.example.learning.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthSessionServiceTest {
    @Mock
    private AuthSessionRepository repository;
    private AuthSessionService service;

    @BeforeEach
    void setUp() { service = new AuthSessionService(repository); }

    @Test
    void rotateRejectsReplayAndRevokesSession() {
        AuthSession session = new AuthSession();
        session.setSid("sid");
        session.setUserId(1L);
        session.setRefreshTokenHash("not-the-presented-token");
        session.setExpiresAt(LocalDateTime.now().plusDays(1));
        when(repository.findBySidForUpdate("sid")).thenReturn(Optional.of(session));

        assertThrows(BusinessException.class,
                () -> service.rotate("sid", 1L, "old", "new", Duration.ofDays(7)));
        verify(repository).save(session);
    }

    @Test
    void revokeOneCannotTouchAnotherUsersSession() {
        AuthSession session = new AuthSession();
        session.setSid("sid");
        session.setUserId(2L);
        when(repository.findBySidForUpdate("sid")).thenReturn(Optional.of(session));
        assertThrows(BusinessException.class, () -> service.revokeOne(1L, "sid"));
    }

    @Test
    void activeCheckUsesLockFreeLookupInsideReadOnlyTransaction() {
        AuthSession session = new AuthSession();
        session.setSid("sid");
        session.setUserId(1L);
        session.setExpiresAt(LocalDateTime.now().plusDays(1));
        when(repository.findBySid("sid")).thenReturn(Optional.of(session));

        assertTrue(service.isActive("sid", 1L));
        verify(repository).findBySid("sid");
    }
}
