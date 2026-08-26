package com.example.learning.file.controller;

import com.example.learning.common.result.Result;
import com.example.learning.file.dto.FilePublicationRequest;
import com.example.learning.file.dto.FilePublicationVO;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理员专用的公开图片受控发布接口。 */
@RestController
@RequestMapping("/api/admin/stored-files")
@PreAuthorize("hasRole('ADMIN')")
public class AdminStoredFileController {

    private final StoredFileService storedFileService;

    public AdminStoredFileController(StoredFileService storedFileService) {
        this.storedFileService = storedFileService;
    }

    @PutMapping("/{id}/publication")
    public Result<FilePublicationVO> updatePublication(@PathVariable Long id,
                                                        @Valid @RequestBody FilePublicationRequest request) {
        StoredFileService.PublicationResult result = storedFileService.updatePublication(
                id, request.published(), request.referenceType(), request.referenceId(), request.reason(),
                SecurityUtils.currentUser());
        return Result.ok(new FilePublicationVO(result.fileId(), result.visibility(), result.publicUrl()));
    }
}
