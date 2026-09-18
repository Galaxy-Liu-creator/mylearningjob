package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.JwtTokenProvider;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.security.TokenBlacklist;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.user.dto.LoginRequest;
import com.example.learning.user.dto.LoginVO;
import com.example.learning.user.dto.RegisterRequest;
import com.example.learning.user.dto.TokenVO;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * AuthService 纯 Mockito 单元测试：注册 / 登录 / 刷新 / 登出。
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Duration REFRESH_TTL = Duration.ofDays(7);

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private AuthSessionService authSessionService;

    @Mock
    private SecurityRateLimiter rateLimiter;

    @Mock
    private TokenBlacklist tokenBlacklist;

    @Mock
    private com.example.learning.user.repository.LoginLogRepository loginLogRepository;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder,
                jwtTokenProvider, tokenBlacklist, loginLogRepository, passwordPolicyService,
                authSessionService, rateLimiter);
    }

    private User user(Long id, String username, Integer status) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setPassword("ENCODED");
        user.setRole("ROLE_USER");
        user.setStatus(status);
        return user;
    }

    // ===== 注册 =====

    @Test
    void register_duplicateUsername_throwsConflict() {
        when(userRepository.existsByUsername("alice")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.register(new RegisterRequest("alice", "pw123456", null)));

        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
        verify(userRepository, never()).save(any());
    }

    @Test
    void register_encodesPasswordAndAppliesDefaults() {
        when(userRepository.existsByUsername("alice")).thenReturn(false);
        when(passwordEncoder.encode("pw123456")).thenReturn("ENCODED");

        authService.register(new RegisterRequest("alice", "pw123456", null));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertEquals("ENCODED", saved.getPassword());
        assertEquals("alice", saved.getUsername());
        assertEquals("alice", saved.getNickname()); // 昵称缺省回落到用户名
        assertEquals("ROLE_USER", saved.getRole());
        assertEquals(1, saved.getStatus());
    }

    @Test
    void register_keepsProvidedNickname() {
        when(userRepository.existsByUsername("bob")).thenReturn(false);
        when(passwordEncoder.encode("pw123456")).thenReturn("ENCODED");

        authService.register(new RegisterRequest("bob", "pw123456", "小博"));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals("小博", captor.getValue().getNickname());
    }

    // ===== 登录 =====

    @Test
    void login_success_returnsBothTokensAndSavesRefresh() {
        User user = user(1L, "alice", 1);
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pw123456", "ENCODED")).thenReturn(true);
        when(jwtTokenProvider.createAccessToken(eq(1L), eq("alice"), eq("ROLE_USER"), eq(0L), anyString()))
                .thenReturn("AT");
        when(jwtTokenProvider.createRefreshToken(eq(1L), eq("alice"), eq("ROLE_USER"), eq(0L), anyString()))
                .thenReturn("RT");
        when(jwtTokenProvider.getRefreshTokenTtl()).thenReturn(REFRESH_TTL);

        LoginVO vo = authService.login(new LoginRequest("alice", "pw123456"), "1.2.3.4", "TestUA");

        assertEquals("AT", vo.accessToken());
        assertEquals("RT", vo.refreshToken());
        assertEquals(1L, vo.user().id());
        assertEquals("alice", vo.user().username());
        verify(authSessionService).createWithSid(anyString(), eq(1L), eq("RT"), eq(REFRESH_TTL),
                eq("1.2.3.4"), eq("TestUA"));
        verify(rateLimiter).clearLoginFailures("alice");

        ArgumentCaptor<com.example.learning.user.entity.LoginLog> logCaptor =
                ArgumentCaptor.forClass(com.example.learning.user.entity.LoginLog.class);
        verify(loginLogRepository).save(logCaptor.capture());
        assertEquals(1L, logCaptor.getValue().getUserId());
        assertEquals("1.2.3.4", logCaptor.getValue().getIp());
        assertEquals("TestUA", logCaptor.getValue().getUserAgent());
    }

    @Test
    void login_unknownUser_throwsUnauthorized() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("ghost", "pw123456"), "1.2.3.4", "TestUA"));

        assertEquals(ErrorCode.UNAUTHORIZED, ex.getErrorCode());
    }

    @Test
    void login_wrongPassword_throwsUnauthorized() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user(1L, "alice", 1)));
        when(passwordEncoder.matches("wrong", "ENCODED")).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("alice", "wrong"), "1.2.3.4", "TestUA"));

        assertEquals(ErrorCode.UNAUTHORIZED, ex.getErrorCode());
        verifyNoInteractions(jwtTokenProvider, authSessionService);
    }

    @Test
    void login_disabledUser_throwsForbidden() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user(1L, "alice", 0)));
        when(passwordEncoder.matches("pw123456", "ENCODED")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("alice", "pw123456"), "1.2.3.4", "TestUA"));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verifyNoInteractions(jwtTokenProvider, authSessionService);
    }

    // ===== 刷新 =====

    private Claims refreshClaims(Long uid) {
        Claims claims = mock(Claims.class);
        when(claims.get(JwtTokenProvider.CLAIM_TYPE, String.class))
                .thenReturn(JwtTokenProvider.TYPE_REFRESH);
        when(jwtTokenProvider.parse("OLD_RT")).thenReturn(claims);
        when(jwtTokenProvider.getUid(claims)).thenReturn(uid);
        return claims;
    }

    @Test
    void refresh_validToken_rotatesAndReturnsNewPair() {
        refreshClaims(1L);
        when(jwtTokenProvider.getSessionId(any(Claims.class))).thenReturn("sid-1");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "alice", 1)));
        when(jwtTokenProvider.createAccessToken(1L, "alice", "ROLE_USER", 0L, "sid-1")).thenReturn("AT2");
        when(jwtTokenProvider.createRefreshToken(1L, "alice", "ROLE_USER", 0L, "sid-1")).thenReturn("RT2");
        when(jwtTokenProvider.getRefreshTokenTtl()).thenReturn(REFRESH_TTL);

        TokenVO tokens = authService.refresh("OLD_RT");

        assertEquals("AT2", tokens.accessToken());
        assertEquals("RT2", tokens.refreshToken());
        verify(authSessionService).rotate("sid-1", 1L, "OLD_RT", "RT2", REFRESH_TTL);
    }

    @Test
    void refresh_malformedToken_throwsRefreshTokenInvalid() {
        when(jwtTokenProvider.parse("BROKEN")).thenThrow(new JwtException("bad token"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.refresh("BROKEN"));

        assertEquals(ErrorCode.REFRESH_TOKEN_INVALID, ex.getErrorCode());
        verifyNoInteractions(authSessionService);
    }

    @Test
    void refresh_accessTokenType_throwsRefreshTokenInvalid() {
        Claims claims = mock(Claims.class);
        when(claims.get(JwtTokenProvider.CLAIM_TYPE, String.class))
                .thenReturn(JwtTokenProvider.TYPE_ACCESS);
        when(jwtTokenProvider.parse("ACCESS_AS_REFRESH")).thenReturn(claims);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.refresh("ACCESS_AS_REFRESH"));

        assertEquals(ErrorCode.REFRESH_TOKEN_INVALID, ex.getErrorCode());
        verifyNoInteractions(authSessionService);
    }

    @Test
    void refresh_rotateRejected_propagatesRefreshTokenInvalid() {
        refreshClaims(1L);
        when(jwtTokenProvider.getSessionId(any(Claims.class))).thenReturn("sid-1");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "alice", 1)));
        when(jwtTokenProvider.createAccessToken(1L, "alice", "ROLE_USER", 0L, "sid-1")).thenReturn("AT2");
        when(jwtTokenProvider.createRefreshToken(1L, "alice", "ROLE_USER", 0L, "sid-1")).thenReturn("RT2");
        when(jwtTokenProvider.getRefreshTokenTtl()).thenReturn(REFRESH_TTL);
        doThrow(new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID))
                .when(authSessionService).rotate("sid-1", 1L, "OLD_RT", "RT2", REFRESH_TTL);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.refresh("OLD_RT"));

        assertEquals(ErrorCode.REFRESH_TOKEN_INVALID, ex.getErrorCode());
    }

    @Test
    void refresh_disabledUser_deletesStoredTokenAndThrowsForbidden() {
        refreshClaims(1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "alice", 0)));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.refresh("OLD_RT"));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(authSessionService).revokeAll(1L);
        verify(authSessionService, never()).rotate(any(), any(), any(), any(), any());
    }

    // ===== 登出 =====

    @Test
    void logout_blacklistsAccessTokenAndDeletesRefresh() {
        Claims claims = mock(Claims.class);
        when(jwtTokenProvider.parse("AT")).thenReturn(claims);
        when(jwtTokenProvider.getUid(claims)).thenReturn(1L);
        when(jwtTokenProvider.getSessionId(claims)).thenReturn("sid-1");
        when(claims.getExpiration()).thenReturn(Date.from(Instant.now().plus(Duration.ofMinutes(10))));
        when(claims.getId()).thenReturn("jti-123");

        authService.logout("AT");

        verify(authSessionService).revokeOne(1L, "sid-1");
        ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(tokenBlacklist).add(eq("jti-123"), ttlCaptor.capture());
        // 黑名单 TTL 约等于 access token 剩余有效期
        assertTrue(ttlCaptor.getValue().compareTo(Duration.ofMinutes(10)) <= 0);
        assertTrue(ttlCaptor.getValue().compareTo(Duration.ofMinutes(9)) > 0);
    }

    @Test
    void logout_invalidToken_isSilentlyIgnored() {
        when(jwtTokenProvider.parse("EXPIRED")).thenThrow(new JwtException("expired"));

        assertDoesNotThrow(() -> authService.logout("EXPIRED"));

        verifyNoInteractions(authSessionService, tokenBlacklist);
    }

    @Test
    void logout_blankToken_isNoop() {
        authService.logout("  ");

        verifyNoInteractions(jwtTokenProvider, authSessionService, tokenBlacklist);
    }

    @Test
    void login_rateLimiterUnavailable_failsClosedBeforeCredentialLookup() {
        doThrow(new BusinessException(ErrorCode.RATE_LIMITER_UNAVAILABLE))
                .when(rateLimiter).assertLoginAllowed("alice", "1.2.3.4");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("alice", "pw123456"), "1.2.3.4", "TestUA"));

        assertEquals(ErrorCode.RATE_LIMITER_UNAVAILABLE, ex.getErrorCode());
        verifyNoInteractions(userRepository, passwordEncoder, authSessionService);
    }
}
