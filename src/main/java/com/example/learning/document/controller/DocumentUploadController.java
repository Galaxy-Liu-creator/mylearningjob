package com.example.learning.document.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.Result;
import com.example.learning.file.dto.UploadResultVO;
import com.example.learning.file.service.FileStorage;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Set;

/**
 * 文档上传 /api/upload（智能导入：pdf/doc/docx/ppt/pptx ≤10MB）。
 * 存储复用 {@link FileStorage}，返回的 url 形如 /upload/yyyy/MM/dd/uuid.ext，
 * 与 DocumentImportService.parseDocument 中 uploadDir + fileUrl.replace("/upload/", "") 的拼接逻辑一致。
 */
@RestController
@RequestMapping("/api/upload")
public class DocumentUploadController {

    private static final long MAX_SIZE = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "doc", "docx", "ppt", "pptx");

    private final FileStorage fileStorage;

    public DocumentUploadController(FileStorage fileStorage) {
        this.fileStorage = fileStorage;
    }

    @PostMapping
    public Result<UploadResultVO> upload(@RequestPart("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择上传文件");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "文档不能超过10MB");
        }
        String original = file.getOriginalFilename();
        String extension = "";
        if (original != null) {
            int dot = original.lastIndexOf('.');
            if (dot >= 0 && dot < original.length() - 1) {
                extension = original.substring(dot + 1).toLowerCase();
            }
        }
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "仅支持 pdf/doc/docx/ppt/pptx 文档");
        }
        String relativePath = fileStorage.store(file);
        return Result.ok(new UploadResultVO("/upload/" + relativePath, file.getOriginalFilename()));
    }
}
