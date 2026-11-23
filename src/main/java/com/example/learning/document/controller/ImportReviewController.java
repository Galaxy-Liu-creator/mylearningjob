package com.example.learning.document.controller;

import com.example.learning.common.result.*;
import com.example.learning.document.dto.*;
import com.example.learning.document.entity.*;
import com.example.learning.document.service.ImportReviewService;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor @Validated
public class ImportReviewController {
    private final ImportReviewService service;

    @GetMapping("/api/admin/import-reviews") @PreAuthorize("hasRole('ADMIN')")
    public Result<PageResult<ImportReviewVO>> list(@RequestParam(defaultValue="1") @Min(1) @Max(1000) int page,
            @RequestParam(defaultValue="10") @Min(1) @Max(50) int size,
            @RequestParam(required=false) TaskStatus status, @RequestParam(required=false) ImportType importType,
            @RequestParam(required=false) @Size(max=200) String keyword) {
        return Result.ok(service.list(SecurityUtils.currentUser(), page, size, status, importType, keyword));
    }

    @PostMapping("/api/admin/import-reviews/{id}/approve") @PreAuthorize("hasRole('ADMIN')")
    public Result<ImportReviewVO> approve(@PathVariable Long id, @Valid @RequestBody ReviewImportRequest request) {
        return Result.ok(service.approve(id, request, SecurityUtils.currentUser()));
    }

    @PostMapping("/api/admin/import-reviews/{id}/reject") @PreAuthorize("hasRole('ADMIN')")
    public Result<ImportReviewVO> reject(@PathVariable Long id, @Valid @RequestBody RejectImportRequest request) {
        return Result.ok(service.reject(id, request, SecurityUtils.currentUser()));
    }

    @PostMapping("/api/import-tasks/{id}/resubmit")
    public Result<ImportReviewVO> resubmit(@PathVariable Long id, @Valid @RequestBody ResubmitImportRequest request) {
        return Result.ok(service.resubmit(id, request, SecurityUtils.currentUser()));
    }
}
