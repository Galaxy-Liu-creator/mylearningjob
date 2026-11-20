package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.JwtTokenProvider;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.security.TokenBlacklist;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.user.dto.LoginRequest;
import com.example.learning.user.dto.LoginVO;
import com.example.learning.user.dto.TokenVO;
import com.example.learning.user.dto.UserVO;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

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
    }

    public LoginVO login(LoginRequest request, String ip, String userAgent) {
        String identifier = request.username().strip();
        if (identifier.contains("@")) identifier = EmailAddress.normalize(identifier);
        rateLimiter.assertLoginAllowed(identifier, ip);
        User user = resolveLoginUser(identifier);
        String account = user == null ? identifier : user.getUsername();
        if (user != null && !account.equals(identifier)) rateLimiter.assertLoginAllowed(account, ip);
        if (user == null) {
            rateLimiter.recordLoginFailure(account, ip);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号或密码错误");
        }
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            rateLimiter.recordLoginFailure(account, ip);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号或密码错误");
        }
        if (Integer.valueOf(1).equals(user.getDeleted())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() == 0) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "账号已被封禁");
        }
        rateLimiter.clearLoginFailures(account);
        TokenVO tokens = issueTokens(user, ip, userAgent);
        recordLogin(user.getId(), ip, userAgent);
        return new LoginVO(tokens.accessToken(), tokens.refreshToken(), UserVO.from(user));
    }

    private User resolveLoginUser(String identifier) {
        if (identifier.contains("@")) {
            return userRepository.findByEmailAndEmailVerifiedTrue(identifier).orElse(null);
        }
        User named = userRepository.findByUsername(identifier).orElse(null);
        if (!identifier.matches("1[3-9][0-9]{9}")) return named;
        var phones = userRepository.findTop2ByPhoneAndPhoneVerifiedTrue(identifier);
        // Legacy numeric usernames and duplicate bindings must never select another account.
        if (phones.size() > 1) return null;
        if (phones.isEmpty()) return named;
        User phone = phones.getFirst();
        return named == null || named.getId().equals(phone.getId()) ? phone : null;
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
            authSessionService.revokeAll(uid);
            throw new BusinessException(ErrorCode.FORBIDDEN, "账号已被封禁");
        }
        if (jwtTokenProvider.getSessionVersion(claims) != sessionVersion(user)) {
            authSessionService.revokeAll(uid);
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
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
                String sid = jwtTokenProvider.getSessionId(claims);
                if (sid != null) authSessionService.revokeOne(uid, sid);
            }
            Duration remaining = Duration.between(Instant.now(), claims.getExpiration().toInstant());
            tokenBlacklist.add(claims.getId(), remaining);
        } catch (JwtException | IllegalArgumentException ignored) {
            // token 已过期/非法，无需处理
        }
    }

    private TokenVO issueTokens(User user, String ip, String userAgent) {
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
