package com.example.learning.admin.controller;

import com.example.learning.admin.dto.AdminUserVO;
import com.example.learning.admin.dto.PasswordResetVO;
import com.example.learning.admin.dto.UserRoleRequest;
import com.example.learning.admin.dto.UserStatusRequest;
import com.example.learning.admin.service.AdminUserService;
import com.example.learning.common.dto.PageQuery;
import com.example.learning.common.result.PageResult;
import com.example.learning.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 契约 5.2 用户管理 /api/admin/users（需 ROLE_ADMIN）
 */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    /** 5.2.1 用户列表 */
    @GetMapping
    public Result<PageResult<AdminUserVO>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @Valid @ModelAttribute PageQuery pageQuery) {
        return Result.ok(adminUserService.list(keyword, status, pageQuery.getPage(), pageQuery.getSize()));
    }

    /** 5.2.2 封禁/解封 */
    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id, @Valid @RequestBody UserStatusRequest request) {
        adminUserService.updateStatus(id, request.status());
        return Result.ok();
    }

    /** 5.2.3 设置角色 */
    @PutMapping("/{id}/role")
    public Result<Void> updateRole(@PathVariable Long id, @Valid @RequestBody UserRoleRequest request) {
        adminUserService.updateRole(id, request.role());
        return Result.ok();
    }

    /** 5.2.4 重置密码 */
    @PutMapping("/{id}/password-reset")
    public Result<PasswordResetVO> resetPassword(@PathVariable Long id) {
        return Result.ok(adminUserService.resetPassword(id));
    }
}
