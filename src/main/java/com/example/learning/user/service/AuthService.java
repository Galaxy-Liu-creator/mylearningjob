package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.JwtTokenProvider;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.security.RefreshTokenStore;
import com.example.learning.security.TokenBlacklist;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.user.dto.LoginRequest;
import com.example.learning.user.dto.LoginVO;
import com.example.learning.user.dto.RegisterRequest;
import com.example.learning.user.dto.TokenVO;
import com.example.learning.user.dto.UserVO;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklist tokenBlacklist;
    private final com.example.learning.user.repository.LoginLogRepository loginLogRepository;
    private final PasswordPolicyService passwordPolicyService;
    private final AuthSessionService authSessionService;
    private final SecurityRateLimiter rateLimiter;
    private final RefreshTokenStore legacyRefreshTokenStore;

    @org.springframework.beans.factory.annotation.Autowired
    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtTokenProvider jwtTokenProvider,
                       TokenBlacklist tokenBlacklist,
                       com.example.learning.user.repository.LoginLogRepository loginLogRepository,
                       PasswordPolicyService passwordPolicyService,
                       AuthSessionService authSessionService,
                       SecurityRateLimiter rateLimiter) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklist = tokenBlacklist;
        this.loginLogRepository = loginLogRepository;
        this.passwordPolicyService = passwordPolicyService;
        this.authSessionService = authSessionService;
        this.rateLimiter = rateLimiter;
        this.legacyRefreshTokenStore = null;
    }

    /** 仅供旧单元测试与迁移期构造；生产容器使用多设备会话构造器。 */
    AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                JwtTokenProvider jwtTokenProvider, RefreshTokenStore refreshTokenStore,
                TokenBlacklist tokenBlacklist,
                com.example.learning.user.repository.LoginLogRepository loginLogRepository,
                PasswordPolicyService passwordPolicyService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklist = tokenBlacklist;
        this.loginLogRepository = loginLogRepository;
        this.passwordPolicyService = passwordPolicyService;
        this.authSessionService = null;
        this.rateLimiter = null;
        this.legacyRefreshTokenStore = refreshTokenStore;
    }

    @Transactional
    public void register(RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new BusinessException(ErrorCode.CONFLICT, "用户名已存在");
        }
        passwordPolicyService.validateUserPassword(request.password(), request.username(), request.nickname(), null);
        User user = new User();
        user.setUsername(request.username());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setNickname(request.nickname() == null || request.nickname().isBlank()
                ? request.username() : request.nickname());
        user.setRole("ROLE_USER");
        user.setStatus(1);
        userRepository.save(user);
    }

    public LoginVO login(LoginRequest request, String ip, String userAgent) {
        if (rateLimiter != null) rateLimiter.assertLoginAllowed(request.username(), ip);
        User user = userRepository.findByUsername(request.username()).orElse(null);
        if (user == null) {
            if (rateLimiter != null) rateLimiter.recordLoginFailure(request.username(), ip);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            if (rateLimiter != null) rateLimiter.recordLoginFailure(request.username(), ip);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (Integer.valueOf(1).equals(user.getDeleted())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() == 0) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "账号已被封禁");
        }
        if (rateLimiter != null) rateLimiter.clearLoginFailures(request.username());
        TokenVO tokens = issueTokens(user, ip, userAgent);
        recordLogin(user.getId(), ip, userAgent);
        return new LoginVO(tokens.accessToken(), tokens.refreshToken(), UserVO.from(user));
    }

    private void recordLogin(Long userId, String ip, String userAgent) {
        com.example.learning.user.entity.LoginLog entry = new com.example.learning.user.entity.LoginLog();
        entry.setUserId(userId);
        entry.setIp(ip);
        entry.setUserAgent(userAgent != null && userAgent.length() > 500
                ? userAgent.substring(0, 500) : userAgent);
        loginLogRepository.save(entry);
    }

    /** 轮换式刷新：校验旧 refreshToken（签名 + Redis 原子 rotate）→ 签发新双 token */
    public TokenVO refresh(String refreshToken) {
        Claims claims;
        try {
            claims = jwtTokenProvider.parse(refreshToken);
        } catch (JwtException | IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        if (!JwtTokenProvider.TYPE_REFRESH.equals(claims.get(JwtTokenProvider.CLAIM_TYPE, String.class))) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        Long uid = jwtTokenProvider.getUid(claims);
        if (uid == null) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        User user = userRepository.findById(uid)
                .orElseThrow(() -> new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID));
        if (user.getStatus() == null || user.getStatus() == 0) {
            if (authSessionService != null) authSessionService.revokeAll(uid); else legacyRefreshTokenStore.delete(uid);
            throw new BusinessException(ErrorCode.FORBIDDEN, "账号已被封禁");
        }
        if (jwtTokenProvider.getSessionVersion(claims) != sessionVersion(user)) {
            if (authSessionService != null) authSessionService.revokeAll(uid); else legacyRefreshTokenStore.delete(uid);
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        }

        if (legacyRefreshTokenStore != null) {
            String newAccessToken = jwtTokenProvider.createAccessToken(
                    user.getId(), user.getUsername(), user.getRole(), sessionVersion(user));
            String newRefreshToken = jwtTokenProvider.createRefreshToken(
                    user.getId(), user.getUsername(), user.getRole(), sessionVersion(user));
            if (!legacyRefreshTokenStore.rotate(uid, refreshToken, newRefreshToken, jwtTokenProvider.getRefreshTokenTtl())) {
                throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID, "refresh token 已失效或重复使用");
            }
            return new TokenVO(newAccessToken, newRefreshToken);
        }
        String sid = jwtTokenProvider.getSessionId(claims);
        if (sid == null) throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        String newAccessToken = jwtTokenProvider.createAccessToken(
                user.getId(), user.getUsername(), user.getRole(), sessionVersion(user), sid);
        String newRefreshToken = jwtTokenProvider.createRefreshToken(
                user.getId(), user.getUsername(), user.getRole(), sessionVersion(user), sid);
        authSessionService.rotate(sid, uid, refreshToken, newRefreshToken, jwtTokenProvider.getRefreshTokenTtl());
        return new TokenVO(newAccessToken, newRefreshToken);
    }

    /** 注销：refresh 删除 + 当前 access 入黑名单（TTL=剩余有效期） */
    public void logout(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            return;
        }
        try {
            Claims claims = jwtTokenProvider.parse(accessToken);
            Long uid = jwtTokenProvider.getUid(claims);
            if (uid != null) {
                if (legacyRefreshTokenStore != null) {
                    legacyRefreshTokenStore.delete(uid);
                } else {
                    String sid = jwtTokenProvider.getSessionId(claims);
                    if (sid != null) authSessionService.revokeOne(uid, sid);
                }
            }
            Duration remaining = Duration.between(Instant.now(), claims.getExpiration().toInstant());
            tokenBlacklist.add(claims.getId(), remaining);
        } catch (JwtException | IllegalArgumentException ignored) {
            // token 已过期/非法，无需处理
        }
    }

    private TokenVO issueTokens(User user, String ip, String userAgent) {
        if (legacyRefreshTokenStore != null) {
            String accessToken = jwtTokenProvider.createAccessToken(
                    user.getId(), user.getUsername(), user.getRole(), sessionVersion(user));
            String refreshToken = jwtTokenProvider.createRefreshToken(
                    user.getId(), user.getUsername(), user.getRole(), sessionVersion(user));
            legacyRefreshTokenStore.save(user.getId(), refreshToken, jwtTokenProvider.getRefreshTokenTtl());
            return new TokenVO(accessToken, refreshToken);
        }
        String sid = UUID.randomUUID().toString();
        String accessToken = jwtTokenProvider.createAccessToken(
                user.getId(), user.getUsername(), user.getRole(), sessionVersion(user), sid);
        String refreshToken = jwtTokenProvider.createRefreshToken(
                user.getId(), user.getUsername(), user.getRole(), sessionVersion(user), sid);
        authSessionService.createWithSid(sid, user.getId(), refreshToken,
                jwtTokenProvider.getRefreshTokenTtl(), ip, userAgent);
        return new TokenVO(accessToken, refreshToken);
    }

    private long sessionVersion(User user) {
        return user.getSessionVersion() == null ? 0L : user.getSessionVersion();
    }
}
