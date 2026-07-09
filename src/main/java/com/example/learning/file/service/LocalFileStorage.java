package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.config.AppProperties;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 本地磁盘存储：根目录取 app.upload.dir。
 */
@Service
public class LocalFileStorage implements FileStorage {

    private static final DateTimeFormatter DATE_DIR = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    private final Path root;

    public LocalFileStorage(AppProperties appProperties) {
        this.root = Paths.get(appProperties.upload().dir()).toAbsolutePath().normalize();
    }

    @Override
    public String store(MultipartFile file) {
        return store(file, null);
    }

    @Override
    public String store(MultipartFile file, String subDir) {
        String original = file.getOriginalFilename();
        String extension = "";
        if (original != null) {
            int dot = original.lastIndexOf('.');
            if (dot >= 0 && dot < original.length() - 1) {
                extension = original.substring(dot).toLowerCase();
            }
        }
        String dateDir = LocalDate.now().format(DATE_DIR);
        String filename = UUID.randomUUID() + extension;
        String relativePath = (subDir == null || subDir.isBlank() ? "" : subDir + "/")
                + dateDir + "/" + filename;
        try {
            Path target = root.resolve(relativePath).normalize();
            if (!target.startsWith(root)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "非法的存储路径");
            }
            Files.createDirectories(target.getParent());
            file.transferTo(target.toFile());
            return relativePath;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件保存失败");
        }
    }

    @Override
    public Resource load(String relativePath) {
        try {
            Path target = root.resolve(relativePath).normalize();
            if (!target.startsWith(root) || !Files.exists(target)) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在");
            }
            return new UrlResource(target.toUri());
        } catch (MalformedURLException e) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在");
        }
    }

    @Override
    public void delete(String relativePath) {
        try {
            Path target = root.resolve(relativePath).normalize();
            if (target.startsWith(root)) {
                Files.deleteIfExists(target);
            }
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件删除失败");
        }
    }
}
