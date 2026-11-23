package com.example.learning.file.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.Result;
import com.example.learning.file.dto.UploadResultVO;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.security.AuthUser;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Set;

/**
 * 契约 6. 文件 /api/files
 */
@RestController
@RequestMapping("/api/files")
public class FileController {

    private static final Set<String> SCENES = Set.of("question", "avatar", "subject-cover");

    private final StoredFileService storedFileService;

    public FileController(StoredFileService storedFileService) {
        this.storedFileService = storedFileService;
    }

    /** 6.1 通用上传（scene=question|avatar|subject-cover，头像≤10MB，其余图片≤5MB；subject-cover 仅管理员） */
    @PostMapping("/upload")
    public Result<UploadResultVO> upload(@RequestPart("file") MultipartFile file,
                                         @RequestParam("scene") String scene,
                                         @AuthenticationPrincipal AuthUser actor) {
        if (!SCENES.contains(scene)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "scene 仅支持 question/avatar/subject-cover");
        }
        if (actor == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if ("subject-cover".equals(scene) && !"ROLE_ADMIN".equals(actor.role())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅管理员可以上传学科封面");
        }
        StoredFile stored = "avatar".equals(scene)
                ? storedFileService.uploadAvatar(actor.id(), file)
                : storedFileService.uploadImage(actor.id(), file);
        return Result.ok(new UploadResultVO(stored.getId(), "/api/files/" + stored.getId() + "/download",
                stored.getOriginalName()));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id,
                                             @RequestParam(value = "inline", defaultValue = "false") boolean inline,
                                             @AuthenticationPrincipal AuthUser actor) {
        StoredFileService.Downloadable downloadable = storedFileService.downloadPrivate(id, actor);
        StoredFile metadata = downloadable.metadata();
        boolean allowInline = inline && metadata.getPurpose() == StoredFile.Purpose.IMAGE;
        ContentDisposition disposition = (allowInline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(metadata.getOriginalName(), java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .contentType(MediaType.parseMediaType(metadata.getDetectedMediaType()))
                .contentLength(metadata.getSizeBytes())
                .body(downloadable.resource());
    }
}
