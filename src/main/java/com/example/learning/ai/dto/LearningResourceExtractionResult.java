package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * AI 提炼学习资源的结果 DTO（含精讲 Markdown、关键点、示例、典型例题与关联配图）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class LearningResourceExtractionResult {
    private String subject;
    private String title;
    private List<Block> blocks;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Block {
        private String title;

        private String summary;

        /** 详尽原理解析（Markdown：概念阐述、工作流程、对比表格、代码块等） */
        @JsonProperty("content_markdown")
        private String contentMarkdown;

        @JsonProperty("key_points")
        private List<String> keyPoints;

        private List<String> examples;

        /** 原文中出现的典型例题、计算题或思考分析题 */
        @JsonProperty("worked_examples")
        private List<WorkedExample> workedExamples;

        /** 关联的重要文档插图 */
        private List<BlockImage> images;

        @JsonProperty("page_range")
        private String pageRange;

        /** 兼容历史 5 参构造（旧测试与历史数据） */
        public Block(String title, String summary, List<String> keyPoints, List<String> examples, String pageRange) {
            this(title, summary, null, keyPoints, examples, List.of(), List.of(), pageRange);
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WorkedExample {
        /** 例题标题或编号（如 "例 1.1"） */
        private String title;

        /** 题干或问题描述 */
        private String prompt;

        /** 解题思路与详细步骤（支持 Markdown） */
        private String solution;

        /** 最终结论或答案（可选） */
        private String answer;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BlockImage {
        /** 文档内图片占位标识，如 IMG_1 */
        @JsonProperty("asset_key")
        private String assetKey;

        /** 服务端校验并回填的受控文件 ID */
        @JsonProperty("stored_file_id")
        private Long storedFileId;

        /** 中文图注 */
        private String caption;

        @JsonProperty("page_no")
        private Integer pageNo;

        private Integer width;

        private Integer height;
    }
}
