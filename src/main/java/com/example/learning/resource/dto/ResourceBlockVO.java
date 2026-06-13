package com.example.learning.resource.dto;

import java.util.List;

/**
 * 知识板块VO
 */
public record ResourceBlockVO(
        Long id,
        Long resourceId,
        String title,
        String summary,
        List<String> keyPoints,
        List<String> examples,
        Integer sort,
        String pageRange
) {
}
