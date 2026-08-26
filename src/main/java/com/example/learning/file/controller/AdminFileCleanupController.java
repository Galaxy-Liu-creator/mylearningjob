package com.example.learning.file.controller;

import com.example.learning.common.result.Result;
import com.example.learning.file.dto.FileCleanupControlRequest;
import com.example.learning.file.dto.FileCleanupControlVO;
import com.example.learning.file.dto.FileCleanupItemAuditVO;
import com.example.learning.file.dto.FileCleanupRunVO;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 受限运维开关：暂停后不再处理新的清理候选。 */
@RestController
@RequestMapping("/api/admin/file-cleanup")
@PreAuthorize("hasRole('ADMIN')")
public class AdminFileCleanupController {

    private final StoredFileService storedFileService;

    public AdminFileCleanupController(StoredFileService storedFileService) {
        this.storedFileService = storedFileService;
    }

    @GetMapping("/control")
    public Result<FileCleanupControlVO> getControl() {
        return Result.ok(toVO(storedFileService.getCleanupControl()));
    }

    @PutMapping("/control")
    public Result<FileCleanupControlVO> updateControl(@Valid @RequestBody FileCleanupControlRequest request) {
        return Result.ok(toVO(storedFileService.updateCleanupControl(
                request.enabled(), request.reason(), SecurityUtils.currentUser())));
    }

    @GetMapping("/runs")
    public Result<List<FileCleanupRunVO>> listRuns(@RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int limit) {
        return Result.ok(storedFileService.listCleanupRuns(page, limit));
    }

    @GetMapping("/runs/{runId}/items")
    public Result<List<FileCleanupItemAuditVO>> listRunItems(@PathVariable Long runId,
                                                             @RequestParam(defaultValue = "0") int page,
                                                             @RequestParam(defaultValue = "100") int limit) {
        return Result.ok(storedFileService.listCleanupItems(runId, page, limit));
    }

    private FileCleanupControlVO toVO(StoredFileService.CleanupControlView value) {
        return new FileCleanupControlVO(value.enabled(), value.updatedAt(), value.updatedByUserId(), value.reason());
    }
}
