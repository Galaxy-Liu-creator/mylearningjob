package com.example.learning.file.service;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件存储抽象：本期为本地磁盘实现，后期可切换 MinIO / OSS。
 */
public interface FileStorage {

    /**
     * 保存文件（按日期分目录 yyyy/MM/dd + UUID 文件名）。
     *
     * @return 相对路径，如 2026/06/11/uuid.png
     */
    String store(MultipartFile file);

    /** 按相对路径加载文件 */
    Resource load(String relativePath);

    /** 按相对路径删除文件 */
    void delete(String relativePath);
}
