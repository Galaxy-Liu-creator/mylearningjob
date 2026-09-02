package com.example.learning.document.controller;

import com.example.learning.common.result.Result;
import com.example.learning.file.dto.UploadResultVO;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.SecurityUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文档上传 /api/upload（智能导入：pdf/doc/docx/ppt/pptx，上限见 app.upload.max-import-bytes，默认 20MB）。
 * 不支持分片上传：超限文件由用户按章节/页码拆分后分别上传。
 * 返回的文件引用只能通过受保护的 stored-file 下载接口访问。
 */
@RestController
@RequestMapping("/api/upload")
public class DocumentUploadController {

    private final StoredFileService storedFileService;

    @org.springframework.beans.factory.annotation.Autowired
    public DocumentUploadController(StoredFileService storedFileService) {
        this.storedFileService = storedFileService;
    }

    @PostMapping
    public Result<UploadResultVO> upload(@RequestPart("file") MultipartFile file) {
        StoredFile stored = storedFileService.uploadImportDocument(SecurityUtils.currentUserId(), file);
        return Result.ok(new UploadResultVO(stored.getId(), "/api/files/" + stored.getId() + "/download",
                stored.getOriginalName()));
    }
}
