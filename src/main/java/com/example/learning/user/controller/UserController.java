package com.example.learning.user.controller;

import com.example.learning.common.result.Result;
import com.example.learning.security.SecurityUtils;
import com.example.learning.user.dto.AvatarVO;
import com.example.learning.user.dto.BindAccountRequest;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.dto.ChangePasswordRequest;
import com.example.learning.user.dto.SendVerifyCodeRequest;
import com.example.learning.user.dto.UpdateProfileRequest;
import com.example.learning.user.dto.UserVO;
import com.example.learning.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 契约 2. 用户 /api/users
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final com.example.learning.security.SecurityRateLimiter rateLimiter;
    private final com.example.learning.security.ClientIpResolver clientIpResolver;

    public UserController(UserService userService, com.example.learning.security.SecurityRateLimiter rateLimiter,
                          com.example.learning.security.ClientIpResolver clientIpResolver) {
        this.userService = userService;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
    }

    /** 2.1 当前用户信息 */
    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.ok(userService.getMe(SecurityUtils.currentUserId()));
    }

    /** 2.2 修改昵称 */
    @PutMapping("/me")
    public Result<UserVO> updateMe(@Valid @RequestBody UpdateProfileRequest request) {
        return Result.ok(userService.updateProfile(SecurityUtils.currentUserId(), request));
    }

    /** 2.3 修改密码 */
    @PutMapping("/me/password")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(SecurityUtils.currentUserId(), request);
        return Result.ok();
    }

    /** 2.4 上传头像 */
    @PostMapping("/me/avatar")
    public Result<AvatarVO> uploadAvatar(@RequestPart("file") MultipartFile file) {
        return Result.ok(userService.uploadAvatar(SecurityUtils.currentUserId(), file));
    }

    /** 2.5 发送绑定验证码（演示环境：验证码输出到后端日志） */
    @PostMapping("/me/verify-code")
    public Result<Void> sendVerifyCode(@Valid @RequestBody SendVerifyCodeRequest request,
                                     jakarta.servlet.http.HttpServletRequest http) {
        rateLimiter.consumeEmailCodeRequest(clientIpResolver.resolve(http));
        userService.sendBindingCode(SecurityUtils.currentUserId(), request);
        return Result.ok();
    }

    /** 2.6 校验并绑定/更换 */
    @PostMapping("/me/binding")
    public Result<UserVO> bind(@Valid @RequestBody BindAccountRequest request) {
        return Result.ok(userService.bind(SecurityUtils.currentUserId(), request));
    }

    /** 2.7 解绑 */
    @DeleteMapping("/me/binding/{channel}")
    public Result<UserVO> unbind(@PathVariable BindingChannel channel) {
        return Result.ok(userService.unbind(SecurityUtils.currentUserId(), channel));
    }

    /** 2.8 最近登录记录（最多 5 条） */
    @GetMapping("/me/login-logs")
    public Result<java.util.List<com.example.learning.user.dto.LoginLogVO>> loginLogs() {
        return Result.ok(userService.recentLoginLogs(SecurityUtils.currentUserId()));
    }

    /** 2.9 注销账号（软删除，需密码确认） */
    @DeleteMapping("/me")
    public Result<Void> deleteMe(@Valid @RequestBody com.example.learning.user.dto.DeleteAccountRequest request) {
        userService.deleteAccount(SecurityUtils.currentUserId(), request.password());
        return Result.ok();
    }
}
