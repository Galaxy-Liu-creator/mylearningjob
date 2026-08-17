package com.example.learning.user.controller;

import com.example.learning.common.result.Result;
import com.example.learning.user.dto.LoginRequest;
import com.example.learning.user.dto.LoginVO;
import com.example.learning.user.dto.RefreshRequest;
import com.example.learning.user.dto.RegisterRequest;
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
    private final PasswordResetService passwordResetService;
    private final AuthSessionService authSessionService;
    private final SessionVersionService sessionVersionService;
    private final ClientIpResolver clientIpResolver;

    public AuthController(AuthService authService, PasswordResetService passwordResetService,
                          AuthSessionService authSessionService, SessionVersionService sessionVersionService,
                          ClientIpResolver clientIpResolver) {
        this.authService = authService;
        this.passwordResetService = passwordResetService;
        this.authSessionService = authSessionService;
        this.sessionVersionService = sessionVersionService;
        this.clientIpResolver = clientIpResolver;
    }

    /** 1.1 注册 */
    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody RegisterRequest request) {
        authService.register(request);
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
