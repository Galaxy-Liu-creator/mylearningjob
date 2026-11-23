package com.example.learning.document.service;

import java.util.List;

/**
 * 富文档解析结果：携带按页分段且内嵌图片占位标记（如 [文档图片 IMG_1 | 第6页 | 800x600]）的结构化文本，
 * 以及通过尺寸/去重/反水印筛选后的有效内嵌图片列表。
 */
public record ParsedDocument(
        String structuredText,
        List<ExtractedImage> images
) {
    public record ExtractedImage(
            String assetKey,
            int pageNo,
            String fileName,
            String contentType,
            byte[] bytes,
            int width,
            int height
    ) {
    }
}
