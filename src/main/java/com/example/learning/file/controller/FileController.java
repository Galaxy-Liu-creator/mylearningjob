package com.example.learning.file.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.Result;
import com.example.learning.file.dto.UploadResultVO;
import com.example.learning.file.service.FileStorage;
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

    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private static final Set<String> SCENES = Set.of("question", "avatar");
    private static final Set<String> IMAGE_CONTENT_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp", "image/gif");

    private final FileStorage fileStorage;

    public FileController(FileStorage fileStorage) {
        this.fileStorage = fileStorage;
    }

    /** 6.1 通用上传（scene=question|avatar，图片≤5MB） */
    @PostMapping("/upload")
    public Result<UploadResultVO> upload(@RequestPart("file") MultipartFile file,
                                         @RequestParam("scene") String scene) {
        if (!SCENES.contains(scene)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "scene 仅支持 question/avatar");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择上传文件");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "图片不能超过5MB");
        }
        if (file.getContentType() == null || !IMAGE_CONTENT_TYPES.contains(file.getContentType())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "仅支持 jpg/png/webp/gif 图片");
        }
        String relativePath = fileStorage.store(file);
        return Result.ok(new UploadResultVO("/upload/" + relativePath, file.getOriginalFilename()));
    }
}
