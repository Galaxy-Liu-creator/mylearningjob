package com.example.learning.resource.dto;

import java.util.List;

/**
 * 知识板块VO（兼容历史字段并新增精讲 Markdown、典型例题与受控配图）
 */
public record ResourceBlockVO(
        Long id,
        Long resourceId,
        String title,
        String summary,
        String contentMarkdown,
        List<String> keyPoints,
        List<String> examples,
        List<WorkedExampleVO> workedExamples,
        List<BlockImageVO> images,
        Integer sort,
        String pageRange
) {
    public record WorkedExampleVO(
            String title,
            String prompt,
            String solution,
            String answer
    ) {
    }

    public record BlockImageVO(
            Long storedFileId,
            String url,
            String caption,
            Integer pageNo,
            Integer width,
            Integer height,
            String assetKey
    ) {
        public BlockImageVO(Long storedFileId, String url, String caption, Integer pageNo, Integer width, Integer height) {
            this(storedFileId, url, caption, pageNo, width, height, null);
        }
    }
}
