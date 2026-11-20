package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.security.SecurityRateLimiter;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.user.dto.RegisterRequest;
import com.example.learning.user.entity.AccountRegistration;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.AccountRegistrationRepository;
import com.example.learning.user.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AccountRegistrationService {
    private final UserRepository users;
    private final AccountRegistrationRepository registrations;
    private final SliderCaptchaService captcha;
    private final SecurityRateLimiter limiter;
    private final PasswordPolicyService passwords;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transaction;

    public AccountRegistrationService(UserRepository users, AccountRegistrationRepository registrations,
            SliderCaptchaService captcha, SecurityRateLimiter limiter, PasswordPolicyService passwords,
            PasswordEncoder encoder, PlatformTransactionManager transactions) {
        this.users = users; this.registrations = registrations; this.captcha = captcha;
        this.limiter = limiter; this.passwords = passwords; this.encoder = encoder;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void register(RegisterRequest request, String ip) {
        limiter.consumeRegistrationAttempt(ip);
        String requestId = request.requestId().toString();
        if (replayed(request)) return;
        checkUsername(request.username());
        checkPhone(request.phone());
        String nickname = request.nickname() == null || request.nickname().isBlank() ? "学习者" : request.nickname().strip();
        passwords.validateUserPassword(request.password(), request.username(), nickname, request.phone());
        String challenge = request.challengeId().toString();
        captcha.assertVerified(challenge, request.requestId(), ip);
        if (registrations.existsByChallengeId(challenge)) throw SliderCaptchaService.invalid();
        String encoded = encoder.encode(request.password());
        try {
            transaction.executeWithoutResult(status -> {
                User user = new User();
                user.setUsername(request.username()); user.setPassword(encoded); user.setNickname(nickname);
                user.setPhone(request.phone());
                user.setPhoneVerified(false);
                user.setRole("ROLE_USER"); user.setStatus(1);
                users.saveAndFlush(user);
                AccountRegistration registration = new AccountRegistration();
                registration.setRequestId(requestId); registration.setChallengeId(challenge); registration.setUserId(user.getId());
                registrations.saveAndFlush(registration);
            });
        } catch (DataIntegrityViolationException e) {
            if (replayed(request)) return;
            checkUsername(request.username());
            checkPhone(request.phone());
            if (registrations.existsByChallengeId(challenge)) throw SliderCaptchaService.invalid();
            throw e;
        }
        // Redis proof expires naturally. Its database uniqueness is the durable one-use boundary,
        // and retaining it allows a database rollback or lost HTTP response to be retried safely.
    }

    private boolean replayed(RegisterRequest request) {
        var previous = registrations.findById(request.requestId().toString());
        if (previous.isEmpty()) return false;
        User user = users.findById(previous.get().getUserId()).orElseThrow(AccountRegistrationService::conflict);
        String nickname = request.nickname() == null || request.nickname().isBlank() ? "学习者" : request.nickname().strip();
        if (!request.username().equals(user.getUsername()) || !nickname.equals(user.getNickname())
                || !java.util.Objects.equals(request.phone(), user.getPhone())
                || !request.challengeId().toString().equals(previous.get().getChallengeId())
                || !Integer.valueOf(0).equals(user.getDeleted()) || !encoder.matches(request.password(), user.getPassword())) {
            throw new BusinessException(ErrorCode.CONFLICT, "注册请求标识已使用，请重新提交");
        }
        return true;
    }

    private void checkUsername(String username) {
        if (users.existsByUsername(username)) throw conflict();
        if (!users.findTop2ByPhoneAndPhoneVerifiedTrue(username).isEmpty())
            throw new BusinessException(ErrorCode.CONFLICT, "该用户名与已有登录手机号冲突，请更换用户名");
    }
    private void checkPhone(String phone) {
        if (phone == null) return;
        if (users.existsByPhoneAndDeleted(phone, 0))
            throw new BusinessException(ErrorCode.CONFLICT, "该手机号已被使用，请使用用户名登录");
        if (users.existsByUsername(phone))
            throw new BusinessException(ErrorCode.CONFLICT, "该号码与已有登录用户名冲突，请使用邮箱注册");
    }
    private static BusinessException conflict() { return new BusinessException(ErrorCode.CONFLICT, "该用户名已被使用，请更换用户名"); }
}
