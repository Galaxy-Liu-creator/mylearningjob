package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.user.dto.EmailRegisterRequest;
import com.example.learning.user.dto.RegistrationCodeVO;
import com.example.learning.user.entity.EmailRegistration;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.EmailRegistrationRepository;
import com.example.learning.user.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@Service
public class EmailRegistrationService {
    private final UserRepository users;
    private final EmailRegistrationRepository registrations;
    private final RegistrationCodeStore codes;
    private final SecurityRateLimiter limiter;
    private final PasswordPolicyService passwords;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transaction;

    public EmailRegistrationService(UserRepository users, EmailRegistrationRepository registrations,
            RegistrationCodeStore codes, SecurityRateLimiter limiter, PasswordPolicyService passwords,
            PasswordEncoder encoder, PlatformTransactionManager transactions) {
        this.users = users;
        this.registrations = registrations;
        this.codes = codes;
        this.limiter = limiter;
        this.passwords = passwords;
        this.encoder = encoder;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public RegistrationCodeVO sendCode(String address, String ip) {
        String email = EmailAddress.normalize(address);
        limiter.consumeRegistrationCodeRequest(ip);
        if (users.findByEmail(email).isPresent()) throw conflict();
        codes.send(email);
        return new RegistrationCodeVO(300, 60);
    }

    public void register(EmailRegisterRequest request, String ip) {
        limiter.consumeRegistrationAttempt(ip);
        String email = EmailAddress.normalize(request.email());
        String requestId = UUID.fromString(request.requestId()).toString();
        if (replayed(requestId, email, request)) return;
        if (users.existsByUsername(request.username())) throw usernameConflict();
        if (users.findByEmail(email).isPresent()) throw conflict();
        String nickname = request.nickname() == null || request.nickname().isBlank()
                ? "学习者" : request.nickname().strip();
        passwords.validateUserPassword(request.password(), request.username(), nickname, email);
        String verificationId = codes.verify(email, request.code());
        String encoded = encoder.encode(request.password());
        try {
            transaction.executeWithoutResult(status -> {
                if (users.existsByUsername(request.username())) throw usernameConflict();
                if (users.findByEmail(email).isPresent()) throw conflict();
                if (registrations.existsByVerificationId(verificationId)) {
                    throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID);
                }
                User user = new User();
                user.setUsername(request.username());
                user.setPassword(encoded);
                user.setNickname(nickname);
                user.setEmail(email);
                user.setEmailVerified(true);
                user.setRole("ROLE_USER");
                user.setStatus(1);
                users.saveAndFlush(user);
                EmailRegistration registration = new EmailRegistration();
                registration.setRequestId(requestId);
                registration.setVerificationId(verificationId);
                registration.setUserId(user.getId());
                registration.setEmail(email);
                registrations.saveAndFlush(registration);
            });
        } catch (DataIntegrityViolationException exception) {
            // The failed transaction has rolled back before resolving a concurrent winner.
            if (replayed(requestId, email, request)) return;
            if (users.existsByUsername(request.username())) throw usernameConflict();
            if (users.findByEmail(email).isPresent()) throw conflict();
            if (registrations.existsByVerificationId(verificationId)) {
                throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID);
            }
            throw exception;
        }
        // A cleanup outage after commit is safely retryable via the durable request_id.
        codes.clear(email, verificationId, false);
    }

    private boolean replayed(String requestId, String email, EmailRegisterRequest request) {
        var previous = registrations.findById(requestId);
        if (previous.isEmpty()) return false;
        EmailRegistration registration = previous.get();
        User user = users.findById(registration.getUserId()).orElseThrow(EmailRegistrationService::conflict);
        if (!email.equals(registration.getEmail()) || !request.username().equals(user.getUsername())
                || !Integer.valueOf(0).equals(user.getDeleted())
                || !encoder.matches(request.password(), user.getPassword())) {
            throw new BusinessException(ErrorCode.CONFLICT, "注册请求标识已使用，请重新提交");
        }
        return true;
    }

    private static BusinessException conflict() {
        return new BusinessException(ErrorCode.CONFLICT, "该邮箱已被使用，请登录或找回密码");
    }

    private static BusinessException usernameConflict() {
        return new BusinessException(ErrorCode.CONFLICT, "该用户名已被使用，请更换用户名");
    }
}
