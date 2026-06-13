package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * AI抽取题库的结果结构
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuestionBankExtractionResult {

    private String subject;

    private List<Chapter> chapters;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Chapter {
        private String name;

        @JsonProperty("knowledge_points")
        private List<String> knowledgePoints;

        private List<QuestionDraft> questions;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QuestionDraft {
        private String type; // SINGLE, MULTIPLE, JUDGE, ESSAY

        private String content;

        private List<Option> options;

        private String answer;

        private String analysis;

        private Integer difficulty;

        @JsonProperty("knowledge_points")
        private List<String> knowledgePoints;

        @JsonProperty("page_no")
        private Integer pageNo;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Option {
        private String label; // A, B, C, D
        private String content;
    }
}
