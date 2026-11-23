package com.example.learning.document.upload;

import com.example.learning.common.result.*;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController @RequestMapping("/api/import-uploads") @RequiredArgsConstructor @Validated
public class ImportUploadController {
    private final ImportUploadService service;
    @PostMapping public Result<ImportUploadVO> start(@Valid @RequestBody StartImportUploadRequest request) {
        return Result.ok(service.start(SecurityUtils.currentUserId(),request));
    }
    @PostMapping("/{id}/file") public Result<ImportUploadVO> file(@PathVariable Long id,@RequestPart("file") MultipartFile file) {
        return Result.ok(service.upload(id,SecurityUtils.currentUserId(),file));
    }
    @PostMapping("/{id}/interrupted") public Result<ImportUploadVO> interrupted(@PathVariable Long id) {
        return Result.ok(service.interrupted(id,SecurityUtils.currentUserId()));
    }
    @PostMapping("/{id}/retry") public Result<ImportUploadVO> retry(@PathVariable Long id,@Valid @RequestBody(required=false) RetryImportUploadRequest request) {
        return Result.ok(service.retry(id,SecurityUtils.currentUserId(),request));
    }
    @DeleteMapping("/{id}") public Result<Void> delete(@PathVariable Long id) {
        service.delete(id,SecurityUtils.currentUserId());
        return Result.ok(null);
    }
    @GetMapping("/{id}") public Result<ImportUploadVO> detail(@PathVariable Long id) {
        return Result.ok(service.detail(id,SecurityUtils.currentUserId()));
    }
    @GetMapping public Result<PageResult<ImportUploadVO>> history(
            @RequestParam(defaultValue="1") @Min(1) @Max(1000) int page,
            @RequestParam(defaultValue="10") @Min(1) @Max(50) int size,
            @RequestParam(required=false) @Size(max=200) String keyword,
            @RequestParam(required=false) @Positive Long subjectId,
            @RequestParam(defaultValue="ALL") String group) {
        return Result.ok(service.history(SecurityUtils.currentUserId(),page,size,keyword,subjectId,group));
    }
}
