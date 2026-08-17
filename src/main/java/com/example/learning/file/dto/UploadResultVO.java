package com.example.learning.file.dto;

/**
 * 上传结果只暴露服务端文件 ID 和受保护下载地址，不暴露磁盘路径。
 */
public record UploadResultVO(Long id, String url, String filename) {
}
