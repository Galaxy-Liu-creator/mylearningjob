package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.user.dto.PhoneRegisterRequest;
import com.example.learning.user.dto.PhoneRegistrationCodeVO;
import com.example.learning.user.entity.PhoneRegistration;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.PhoneRegistrationRepository;
import com.example.learning.user.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.UUID;

@Service
public class PhoneRegistrationService {
    private final UserRepository users;
    private final PhoneRegistrationRepository registrations;
    private final PhoneRegistrationCodes codes;
    private final SecurityRateLimiter limiter;
    private final PasswordPolicyService passwords;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transaction;

    public PhoneRegistrationService(UserRepository users, PhoneRegistrationRepository registrations,
            PhoneRegistrationCodes codes, SecurityRateLimiter limiter, PasswordPolicyService passwords,
            PasswordEncoder encoder, PlatformTransactionManager transactions) {
        this.users = users; this.registrations = registrations; this.codes = codes;
        this.limiter = limiter; this.passwords = passwords; this.encoder = encoder;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public PhoneRegistrationCodeVO sendCode(String phone, String ip) {
        limiter.consumeRegistrationCodeRequest(ip);
        if (users.existsByPhoneAndDeleted(phone, 0)) throw phoneConflict();
        if (users.existsByUsername(phone)) throw new BusinessException(ErrorCode.CONFLICT,
                "该号码与已有登录用户名冲突，请使用邮箱注册");
        return new PhoneRegistrationCodeVO(codes.send(phone, ip), 300, 60);
    }

    public void register(PhoneRegisterRequest request, String ip) {
        limiter.consumeRegistrationAttempt(ip);
        String requestId = UUID.fromString(request.requestId()).toString();
        String verificationId = UUID.fromString(request.verificationId()).toString();
        if (replayed(requestId, request)) return;
        checkConflicts(request);
        String nickname = request.nickname() == null || request.nickname().isBlank() ? "学习者" : request.nickname().strip();
        passwords.validateUserPassword(request.password(), request.username(), nickname, request.phone());
        if (registrations.existsByVerificationId(verificationId)) throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID);
        codes.verify(request.phone(), verificationId, request.code());
        String encoded = encoder.encode(request.password());
        try {
            transaction.executeWithoutResult(status -> {
                User user = new User(); user.setUsername(request.username()); user.setPassword(encoded);
                user.setNickname(nickname); user.setPhone(request.phone()); user.setPhoneVerified(true);
                user.setRole("ROLE_USER"); user.setStatus(1);
                users.saveAndFlush(user);
                PhoneRegistration registration = new PhoneRegistration();
                registration.setRequestId(requestId); registration.setVerificationId(verificationId);
                registration.setUserId(user.getId()); registration.setPhone(request.phone());
                registrations.saveAndFlush(registration);
            });
        } catch (DataIntegrityViolationException exception) {
            if (replayed(requestId, request)) return;
            checkConflicts(request);
            if (registrations.existsByVerificationId(verificationId)) throw new BusinessException(ErrorCode.VERIFY_CODE_INVALID);
            throw exception;
        }
        // Proof expires naturally. Durable DB consumption rejects reuse even if Redis is restored.
    }

    private boolean replayed(String requestId, PhoneRegisterRequest request) {
        var previous = registrations.findById(requestId);
        if (previous.isEmpty()) return false;
        var registration = previous.get();
        User user = users.findById(registration.getUserId()).orElseThrow(PhoneRegistrationService::phoneConflict);
        if (!request.phone().equals(registration.getPhone()) || !request.username().equals(user.getUsername())
                || !Integer.valueOf(0).equals(user.getDeleted()) || !encoder.matches(request.password(), user.getPassword())) {
            throw new BusinessException(ErrorCode.CONFLICT, "注册请求标识已使用，请重新提交");
        }
        return true;
    }

    private void checkConflicts(PhoneRegisterRequest request) {
        if (users.existsByUsername(request.username())) throw new BusinessException(ErrorCode.CONFLICT, "该用户名已被使用，请更换用户名");
        if (users.existsByPhoneAndDeleted(request.phone(), 0)) throw phoneConflict();
        if (users.existsByUsername(request.phone())) throw new BusinessException(ErrorCode.CONFLICT,
                "该号码与已有登录用户名冲突，请使用邮箱注册");
        if (!users.findTop2ByPhoneAndPhoneVerifiedTrue(request.username()).isEmpty()) {
            throw new BusinessException(ErrorCode.CONFLICT, "该用户名与已有登录手机号冲突，请更换用户名");
        }
    }

    private static BusinessException phoneConflict() {
        return new BusinessException(ErrorCode.CONFLICT, "该手机号已被使用，请登录或找回密码");
    }
}
