package com.example.learning.file.service;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;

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

    /**
     * 保存文件到指定子目录（subDir/yyyy/MM/dd + UUID 文件名）。
     * 用于需要归属隔离的场景（如 AI 助教附件按用户分目录）。
     *
     * @return 相对路径，如 assistant/5/2026/07/08/uuid.png
     */
    String store(MultipartFile file, String subDir);

    /** 使用服务端生成的对象键保存文件；对象键不得来自用户输入。 */
    void storeAs(MultipartFile file, String storageKey);

    /** 使用服务端生成的对象键保存字节内容（用于文档派生图片等受控资产）。 */
    default void storeBytes(byte[] bytes, String storageKey) {
        throw new UnsupportedOperationException("当前存储实现不支持直接写入字节数组");
    }

    /** 按相对路径加载文件 */
    Resource load(String relativePath);

    /** 返回已通过根目录和符号链接校验的真实路径。 */
    Path path(String storageKey);

    /** 按相对路径删除文件 */
    void delete(String relativePath);
}
