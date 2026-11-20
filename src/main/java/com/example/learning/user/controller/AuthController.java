package com.example.learning.user.controller;

import com.example.learning.common.result.Result;
import com.example.learning.user.dto.LoginRequest;
import com.example.learning.user.dto.LoginVO;
import com.example.learning.user.dto.RefreshRequest;
import com.example.learning.user.dto.EmailRegisterRequest;
import com.example.learning.user.dto.RegistrationCodeRequest;
import com.example.learning.user.dto.RegistrationCodeVO;
import com.example.learning.user.service.EmailRegistrationService;
import com.example.learning.user.service.PhoneRegistrationService;
import com.example.learning.user.dto.PhoneRegisterRequest;
import com.example.learning.user.dto.PhoneRegistrationCodeRequest;
import com.example.learning.user.dto.PhoneRegistrationCodeVO;
import com.example.learning.user.dto.TokenVO;
import com.example.learning.user.dto.PasswordResetRequest;
import com.example.learning.user.dto.PasswordResetConfirmRequest;
import com.example.learning.user.dto.PasswordResetTicketVO;
import com.example.learning.user.dto.PasswordResetVerifyRequest;
import com.example.learning.user.service.AuthService;
import com.example.learning.user.service.PasswordResetService;
import com.example.learning.security.ClientIpResolver;
import com.example.learning.security.SecurityUtils;
import com.example.learning.security.AuthUser;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 契约 1. 认证 /api/auth
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final EmailRegistrationService emailRegistrationService;
    private final PasswordResetService passwordResetService;
    private final AuthSessionService authSessionService;
    private final SessionVersionService sessionVersionService;
    private final ClientIpResolver clientIpResolver;
    private final PhoneRegistrationService phoneRegistrationService;
    private final com.example.learning.user.service.AccountRegistrationService accountRegistrationService;
    private final com.example.learning.user.service.SliderCaptchaService sliderCaptchaService;
    private final com.example.learning.user.service.PnvsProperties sms;

    public AuthController(AuthService authService, PasswordResetService passwordResetService,
                          AuthSessionService authSessionService, SessionVersionService sessionVersionService,
                          ClientIpResolver clientIpResolver, EmailRegistrationService emailRegistrationService,
                          PhoneRegistrationService phoneRegistrationService,
                          com.example.learning.user.service.AccountRegistrationService accountRegistrationService,
                          com.example.learning.user.service.SliderCaptchaService sliderCaptchaService,
                          com.example.learning.user.service.PnvsProperties sms) {
        this.authService = authService;
        this.emailRegistrationService = emailRegistrationService;
        this.passwordResetService = passwordResetService;
        this.authSessionService = authSessionService;
        this.sessionVersionService = sessionVersionService;
        this.clientIpResolver = clientIpResolver;
        this.phoneRegistrationService = phoneRegistrationService;
        this.accountRegistrationService = accountRegistrationService;
        this.sliderCaptchaService = sliderCaptchaService;
        this.sms = sms;
    }

    @GetMapping("/register/options")
    public Result<java.util.Map<String, Boolean>> registrationOptions() {
        return Result.ok(java.util.Map.of("phoneRegistrationEnabled", sms.enabled()));
    }

    @PostMapping("/register/slider")
    public Result<com.example.learning.user.dto.SliderChallengeVO> slider(
            @Valid @RequestBody com.example.learning.user.dto.SliderChallengeRequest request, HttpServletRequest http) {
        return Result.ok(sliderCaptchaService.create(request.requestId(), clientIpResolver.resolve(http)));
    }

    @PostMapping("/register/slider/verify")
    public Result<Void> verifySlider(@Valid @RequestBody com.example.learning.user.dto.SliderVerifyRequest request,
                                     HttpServletRequest http) {
        sliderCaptchaService.verify(request.challengeId(), request.requestId(), request.offset(), clientIpResolver.resolve(http));
        return Result.ok();
    }

    @PostMapping("/register/account")
    public Result<Void> registerAccount(@Valid @RequestBody com.example.learning.user.dto.RegisterRequest request,
                                       HttpServletRequest http) {
        accountRegistrationService.register(request, clientIpResolver.resolve(http));
        return Result.ok();
    }

    /** 1.1 注册 */
    @PostMapping({"/register", "/register/email"})
    public Result<Void> register(@Valid @RequestBody EmailRegisterRequest request, HttpServletRequest http) {
        emailRegistrationService.register(request, clientIpResolver.resolve(http));
        return Result.ok();
    }

    @PostMapping("/register/email-code")
    public Result<RegistrationCodeVO> registrationCode(@Valid @RequestBody RegistrationCodeRequest request,
                                                      HttpServletRequest http) {
        return Result.ok(emailRegistrationService.sendCode(request.email(), clientIpResolver.resolve(http)));
    }

    /** 1.12 手机号注册发码 */
    @PostMapping("/register/phone-code")
    public Result<PhoneRegistrationCodeVO> phoneRegistrationCode(
            @Valid @RequestBody PhoneRegistrationCodeRequest request, HttpServletRequest http) {
        return Result.ok(phoneRegistrationService.sendCode(request.phone(), clientIpResolver.resolve(http)));
    }

    @PostMapping("/register/phone")
    public Result<Void> registerPhone(@Valid @RequestBody PhoneRegisterRequest request,
                                     HttpServletRequest http) {
        phoneRegistrationService.register(request, clientIpResolver.resolve(http));
        return Result.ok();
    }

    /** 1.2 登录（记录 IP/UA 登录日志） */
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return Result.ok(authService.login(request, clientIpResolver.resolve(http), http.getHeader("User-Agent")));
    }

    /** 1.3 刷新（双 token 轮换） */
    @PostMapping("/refresh")
    public Result<TokenVO> refresh(@Valid @RequestBody RefreshRequest request) {
        return Result.ok(authService.refresh(request.refreshToken()));
    }

    /** 1.4 登出 */
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        authService.logout(token);
        return Result.ok();
    }

    @PostMapping("/password-reset/request")
    public Result<Void> requestPasswordReset(@Valid @RequestBody PasswordResetRequest request,
                                             HttpServletRequest http) {
        passwordResetService.request(request.email(), clientIpResolver.resolve(http));
        return Result.ok();
    }

    @PostMapping("/password-reset/verify")
    public Result<PasswordResetTicketVO> verifyPasswordResetCode(
            @Valid @RequestBody PasswordResetVerifyRequest request, HttpServletRequest http) {
        String ticket = passwordResetService.verifyCode(
                request.email(), request.code(), clientIpResolver.resolve(http));
        return Result.ok(new PasswordResetTicketVO(ticket));
    }

    @PostMapping("/password-reset/confirm")
    public Result<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request,
                                             HttpServletRequest http) {
        passwordResetService.confirm(request.ticket(), request.newPassword(), request.confirmPassword(),
                clientIpResolver.resolve(http));
        return Result.ok();
    }

    @GetMapping("/sessions")
    public Result<List<AuthSessionService.AuthSessionView>> sessions() {
        AuthUser actor = SecurityUtils.currentUser();
        return Result.ok(authSessionService.list(actor.id(), actor.sid()));
    }

    @DeleteMapping("/sessions/{sid}")
    public Result<Void> revokeSession(@PathVariable String sid) {
        authSessionService.revokeOne(SecurityUtils.currentUserId(), sid);
        return Result.ok();
    }

    @DeleteMapping("/sessions")
    public Result<Void> revokeAllSessions() {
        sessionVersionService.revokeAll(SecurityUtils.currentUserId());
        return Result.ok();
    }
}
