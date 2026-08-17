package com.example.learning.document.controller;

import com.example.learning.common.result.Result;
import com.example.learning.file.dto.UploadResultVO;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.file.service.FileStorage;
import com.example.learning.security.SecurityUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文档上传 /api/upload（智能导入：pdf/doc/docx/ppt/pptx ≤10MB）。
 * 存储复用 {@link FileStorage}，返回的 url 形如 /upload/yyyy/MM/dd/uuid.ext，
 * 与 DocumentImportService.parseDocument 中 uploadDir + fileUrl.replace("/upload/", "") 的拼接逻辑一致。
 */
@RestController
@RequestMapping("/api/upload")
public class DocumentUploadController {

    private final StoredFileService storedFileService;

    @org.springframework.beans.factory.annotation.Autowired
    public DocumentUploadController(StoredFileService storedFileService) {
        this.storedFileService = storedFileService;
    }

    DocumentUploadController(FileStorage ignoredLegacyStorage) {
        this.storedFileService = null;
    }

    @PostMapping
    public Result<UploadResultVO> upload(@RequestPart("file") MultipartFile file) {
        StoredFile stored = storedFileService.uploadImportDocument(SecurityUtils.currentUserId(), file);
        return Result.ok(new UploadResultVO(stored.getId(), "/api/files/" + stored.getId() + "/download",
                stored.getOriginalName()));
    }
}
