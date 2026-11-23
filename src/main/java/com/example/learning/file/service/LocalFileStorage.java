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
import java.nio.file.LinkOption;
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
            Path target = safeTarget(relativePath, false);
            Files.createDirectories(target.getParent());
            rejectSymbolicLinks(target);
            file.transferTo(target.toFile());
            return relativePath;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件保存失败");
        }
    }

    @Override
    public void storeAs(MultipartFile file, String storageKey) {
        Path target = safeTarget(storageKey, false);
        try {
            Files.createDirectories(target.getParent());
            rejectSymbolicLinks(target);
            file.transferTo(target.toFile());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件保存失败");
        }
    }

    @Override
    public void storeBytes(byte[] bytes, String storageKey) {
        Path target = safeTarget(storageKey, false);
        try {
            Files.createDirectories(target.getParent());
            rejectSymbolicLinks(target);
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件保存失败");
        }
    }

    @Override
    public Resource load(String relativePath) {
        try {
            Path target = path(relativePath);
            return new UrlResource(target.toUri());
        } catch (MalformedURLException e) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在");
        }
    }

    @Override
    public void delete(String relativePath) {
        try {
            Path target = safeTarget(relativePath, false);
            rejectSymbolicLinks(target);
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "只允许删除普通文件");
            }
            Files.deleteIfExists(target);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件删除失败");
        }
    }

    @Override
    public Path path(String storageKey) {
        Path target = safeTarget(storageKey, true);
        try {
            rejectSymbolicLinks(target);
            Path realRoot = root.toRealPath(LinkOption.NOFOLLOW_LINKS);
            Path realTarget = target.toRealPath(LinkOption.NOFOLLOW_LINKS);
            if (!realTarget.startsWith(realRoot) || !Files.isRegularFile(realTarget, LinkOption.NOFOLLOW_LINKS)) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在");
            }
            return realTarget;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在");
        }
    }

    private Path safeTarget(String storageKey, boolean mustExist) {
        if (storageKey == null || storageKey.isBlank() || storageKey.indexOf('\0') >= 0
                || storageKey.contains("\\") || storageKey.contains(":") || storageKey.contains("%")
                || Paths.get(storageKey).isAbsolute()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "非法的存储路径");
        }
        Path relative = Paths.get(storageKey);
        for (Path segment : relative) {
            if (".".equals(segment.toString()) || "..".equals(segment.toString())) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "非法的存储路径");
            }
        }
        Path target = root.resolve(relative).normalize();
        if (target.equals(root) || !target.startsWith(root)
                || (mustExist && !Files.exists(target, LinkOption.NOFOLLOW_LINKS))) {
            throw new BusinessException(mustExist ? ErrorCode.NOT_FOUND : ErrorCode.PARAM_ERROR, "非法的存储路径");
        }
        return target;
    }

    private void rejectSymbolicLinks(Path target) throws IOException {
        if (target == null) return;
        Path current = root;
        Path relative = root.relativize(target.toAbsolutePath().normalize());
        for (Path segment : relative) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "禁止使用符号链接路径");
            }
        }
    }
}
