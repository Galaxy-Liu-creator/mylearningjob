package com.example.learning.file.controller;

import com.example.learning.common.result.Result;
import com.example.learning.file.dto.FileCleanupControlRequest;
import com.example.learning.file.dto.FileCleanupControlVO;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 受限运维开关：暂停后不再处理新的清理候选。 */
@RestController
@RequestMapping("/api/admin/file-cleanup")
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

    private FileCleanupControlVO toVO(StoredFileService.CleanupControlView value) {
        return new FileCleanupControlVO(value.enabled(), value.updatedAt(), value.updatedByUserId(), value.reason());
    }
}
