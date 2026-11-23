package com.example.learning.assistant.controller;

import com.example.learning.assistant.dto.AttachmentUploadVO;
import com.example.learning.assistant.service.AssistantAttachmentService;
import com.example.learning.common.result.Result;
import com.example.learning.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI 助教附件上传 /api/assistant/attachments。
 * 文档/代码上限见 app.upload.max-attachment-bytes（默认 20MB），图片（png/jpg/jpeg/gif/webp）≤5MB；
 * 可传 subjectId 绑定所属学科（防止跨学科复用临时附件），返回的 id/url 在提问时随 AskRequest.attachments 回传。
 */
@RestController
@RequestMapping("/api/assistant/attachments")
@RequiredArgsConstructor
public class AssistantAttachmentController {

    private final AssistantAttachmentService attachmentService;

    @PostMapping
    public Result<AttachmentUploadVO> upload(@RequestPart("file") MultipartFile file,
                                             @RequestParam(value = "subjectId", required = false) Long subjectId) {
        return Result.ok(attachmentService.upload(SecurityUtils.currentUserId(), subjectId, file));
    }
}
