package com.example.learning.document.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * 文档解析服务
 * 使用Apache Tika解析PDF、Word、PPT、Excel等文档
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentParserService {

    private final Tika tika = new Tika();

    /**
     * 解析文档，提取文本内容
     *
     * @param filePath 文件路径
     * @return 提取的文本
     */
    public String parseDocument(String filePath) {
        File file = new File(filePath);
        if (!file.exists()) {
            throw new RuntimeException("文件不存在: " + filePath);
        }

        log.info("开始解析文档: {}", filePath);

        try (InputStream inputStream = new FileInputStream(file)) {
            String text = tika.parseToString(inputStream);
            log.info("文档解析完成, 提取文本长度: {}", text.length());
            return text;
        } catch (IOException e) {
            log.error("读取文件失败: {}", filePath, e);
            throw new RuntimeException("读取文件失败: " + e.getMessage(), e);
        } catch (TikaException e) {
            log.error("解析文档失败: {}", filePath, e);
            throw new RuntimeException("解析文档失败: " + e.getMessage(), e);
        }
    }

    /**
     * 检测文档类型
     */
    public String detectFileType(String filePath) {
        File file = new File(filePath);
        try (InputStream inputStream = new FileInputStream(file)) {
            return tika.detect(inputStream);
        } catch (IOException e) {
            log.error("检测文件类型失败: {}", filePath, e);
            return "application/octet-stream";
        }
    }
}
