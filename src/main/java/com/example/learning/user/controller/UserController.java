package com.example.learning.user.controller;

import com.example.learning.common.result.Result;
import com.example.learning.security.SecurityUtils;
import com.example.learning.user.dto.AvatarVO;
import com.example.learning.user.dto.ChangePasswordRequest;
import com.example.learning.user.dto.UpdateProfileRequest;
import com.example.learning.user.dto.UserVO;
import com.example.learning.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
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

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** 2.1 当前用户信息 */
    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.ok(userService.getMe(SecurityUtils.currentUserId()));
    }

    /** 2.2 修改昵称/邮箱 */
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
}
