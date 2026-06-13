package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * AI抽取学习资源的结果结构
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LearningResourceExtractionResult {

    private String subject;

    private String title;

    private List<Block> blocks;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Block {
        private String title;

        private String summary;

        @JsonProperty("key_points")
        private List<String> keyPoints;

        private List<String> examples;

        @JsonProperty("page_range")
        private String pageRange;
    }
}
