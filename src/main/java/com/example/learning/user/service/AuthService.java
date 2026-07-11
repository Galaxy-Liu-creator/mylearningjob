package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.JwtTokenProvider;
import com.example.learning.security.RefreshTokenStore;
import com.example.learning.security.TokenBlacklist;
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

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenStore refreshTokenStore;
    private final TokenBlacklist tokenBlacklist;
    private final com.example.learning.user.repository.LoginLogRepository loginLogRepository;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtTokenProvider jwtTokenProvider, RefreshTokenStore refreshTokenStore,
                       TokenBlacklist tokenBlacklist,
                       com.example.learning.user.repository.LoginLogRepository loginLogRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.refreshTokenStore = refreshTokenStore;
        this.tokenBlacklist = tokenBlacklist;
        this.loginLogRepository = loginLogRepository;
    }

    @Transactional
    public void register(RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new BusinessException(ErrorCode.CONFLICT, "用户名已存在");
        }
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
        User user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误"));
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (Integer.valueOf(1).equals(user.getDeleted())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() == 0) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "账号已被封禁");
        }
        TokenVO tokens = issueTokens(user);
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
            refreshTokenStore.delete(uid);
            throw new BusinessException(ErrorCode.FORBIDDEN, "账号已被封禁");
        }

        // 生成新 token，然后原子轮换：若 rotate 返回 false，说明旧 token 已失效或发生并发重放
        String newAccessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getUsername(), user.getRole());
        String newRefreshToken = jwtTokenProvider.createRefreshToken(user.getId(), user.getUsername(), user.getRole());
        boolean rotated = refreshTokenStore.rotate(uid, refreshToken, newRefreshToken, jwtTokenProvider.getRefreshTokenTtl());
        if (!rotated) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID, "refresh token 已失效或重复使用");
        }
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
                refreshTokenStore.delete(uid);
            }
            Duration remaining = Duration.between(Instant.now(), claims.getExpiration().toInstant());
            tokenBlacklist.add(claims.getId(), remaining);
        } catch (JwtException | IllegalArgumentException ignored) {
            // token 已过期/非法，无需处理
        }
    }

    private TokenVO issueTokens(User user) {
        String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getUsername(), user.getRole());
        String refreshToken = jwtTokenProvider.createRefreshToken(user.getId(), user.getUsername(), user.getRole());
        refreshTokenStore.save(user.getId(), refreshToken, jwtTokenProvider.getRefreshTokenTtl());
        return new TokenVO(accessToken, refreshToken);
    }
}
