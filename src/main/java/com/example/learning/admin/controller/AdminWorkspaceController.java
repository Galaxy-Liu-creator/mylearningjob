package com.example.learning.admin.controller;

import com.example.learning.admin.dto.AdminWorkspaceVO;
import com.example.learning.admin.service.AdminWorkspaceService;
import com.example.learning.common.result.Result;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/workspace")
@PreAuthorize("hasRole('ADMIN')")
public class AdminWorkspaceController {
    private final AdminWorkspaceService service;
    public AdminWorkspaceController(AdminWorkspaceService service) { this.service = service; }
    @GetMapping
    public Result<AdminWorkspaceVO> snapshot() { return Result.ok(service.snapshot()); }
}
