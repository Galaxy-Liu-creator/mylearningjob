package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.RedisRateLimitCounterStore;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import com.example.learning.user.service.sender.CodeSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class PasswordResetService {
    private static final Duration CODE_TTL = Duration.ofMinutes(10);
    private static final Duration TICKET_TTL = Duration.ofMinutes(10);
    private static final int MAX_CODE_TRIES = 5;
    private static final String CODE_PREFIX = "security:password-reset:code:";
    private static final String TRIES_PREFIX = "security:password-reset:tries:";
    private static final String TICKET_PREFIX = "security:password-reset:ticket:";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DefaultRedisScript<String> GET_DELETE = new DefaultRedisScript<>(
            "local v=redis.call('GET',KEYS[1]); if v then redis.call('DEL',KEYS[1]); end; return v", String.class);

    private final UserRepository userRepository;
    private final StringRedisTemplate redis;
    private final RedisRateLimitCounterStore counterStore;
    private final CodeSender codeSender;
    private final SecurityRateLimiter rateLimiter;
    private final PasswordPolicyService passwordPolicyService;
    private final PasswordEncoder passwordEncoder;
    private final SessionVersionService sessionVersionService;

    public void request(String email, String ip) {
        String normalizedEmail = normalizeEmail(email);
        rateLimiter.consumePasswordResetRequest(normalizedEmail, ip);
        Optional<User> candidate = userRepository.findByEmail(normalizedEmail);
        candidate.filter(user -> Boolean.TRUE.equals(user.getEmailVerified())
                        && user.getStatus() != null && user.getStatus() == 1)
                .ifPresent(user -> {
                    String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
                    String emailDigest = sha256(normalizedEmail);
                    try {
                        redis.opsForValue().set(CODE_PREFIX + emailDigest, sha256(code), CODE_TTL);
                        redis.delete(TRIES_PREFIX + emailDigest);
                    } catch (RuntimeException exception) {
                        throw rateLimiter.unavailable("password_reset_request", exception);
                    }
                    try {
                        codeSender.send(BindingChannel.EMAIL, user.getEmail(), code);
                    } catch (RuntimeException exception) {
                        log.error("password reset delivery unavailable, userId={}, type={}",
                                user.getId(), exception.getClass().getSimpleName());
                    }
                });
        log.info("security_audit=password_reset_requested");
    }

    public String verifyCode(String email, String code, String ip) {
        rateLimiter.consumePasswordResetAttempt(ip);
        String normalizedEmail = normalizeEmail(email);
        String emailDigest = sha256(normalizedEmail);
        String codeKey = CODE_PREFIX + emailDigest;
        String triesKey = TRIES_PREFIX + emailDigest;
        String storedHash;
        try {
            storedHash = redis.opsForValue().get(codeKey);
        } catch (RuntimeException exception) {
            throw rateLimiter.unavailable("password_reset_verify", exception);
        }
        if (storedHash == null || !MessageDigest.isEqual(
                storedHash.getBytes(StandardCharsets.US_ASCII), sha256(code).getBytes(StandardCharsets.US_ASCII))) {
            if (storedHash != null) {
                try {
                    long tries = counterStore.incrementWithTtl(triesKey, CODE_TTL);
                    if (tries >= MAX_CODE_TRIES) {
                        redis.delete(codeKey);
                        redis.delete(triesKey);
                    }
                } catch (RuntimeException exception) {
                    throw rateLimiter.unavailable("password_reset_verify", exception);
                }
            }
            throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID, "验证码错误或已失效");
        }
        User user = userRepository.findByEmail(normalizedEmail)
                .filter(candidate -> Boolean.TRUE.equals(candidate.getEmailVerified())
                        && candidate.getStatus() != null && candidate.getStatus() == 1)
                .orElseThrow(() -> new BusinessException(ErrorCode.VERIFY_CODE_INVALID));
        try {
            redis.delete(codeKey);
            redis.delete(triesKey);
        } catch (RuntimeException exception) {
            throw rateLimiter.unavailable("password_reset_verify", exception);
        }
        String ticket = randomToken();
        try {
            redis.opsForValue().set(TICKET_PREFIX + sha256(ticket), user.getId().toString(), TICKET_TTL);
        } catch (RuntimeException exception) {
            throw rateLimiter.unavailable("password_reset_verify", exception);
        }
        log.info("security_audit=password_reset_email_verified userId={}", user.getId());
        return ticket;
    }

    @Transactional
    public void confirm(String ticket, String newPassword, String confirmPassword, String ip) {
        rateLimiter.consumePasswordResetAttempt(ip);
        if (!newPassword.equals(confirmPassword)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "两次输入的密码不一致");
        }
        String ticketKey = TICKET_PREFIX + sha256(ticket);
        String userId;
        try {
            userId = redis.opsForValue().get(ticketKey);
        } catch (RuntimeException exception) {
            throw rateLimiter.unavailable("password_reset_confirm", exception);
        }
        if (userId == null) throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID, "重置凭证错误或已失效");
        User user = userRepository.findById(Long.valueOf(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.VERIFY_CODE_INVALID));
        if ("ROLE_ADMIN".equals(user.getRole()) || "ROLE_REVIEWER".equals(user.getRole())) {
            passwordPolicyService.validatePrivilegedPassword(newPassword, user.getUsername(), user.getNickname(), user.getEmail());
        } else {
            passwordPolicyService.validateUserPassword(newPassword, user.getUsername(), user.getNickname(), user.getEmail());
        }
        String consumedUserId;
        try {
            consumedUserId = redis.execute(GET_DELETE, List.of(ticketKey));
        } catch (RuntimeException exception) {
            throw rateLimiter.unavailable("password_reset_confirm", exception);
        }
        if (!userId.equals(consumedUserId)) {
            throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID, "重置凭证错误或已失效");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        userRepository.save(user);
        sessionVersionService.revokeAll(user.getId());
        log.info("security_audit=password_reset_completed userId={}", user.getId());
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
