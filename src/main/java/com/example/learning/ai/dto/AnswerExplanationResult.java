package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * AI答案解析结果结构
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AnswerExplanationResult {

    @JsonProperty("knowledge_points")
    private List<String> knowledgePoints;

    @JsonProperty("solution_steps")
    private List<String> solutionSteps;

    @JsonProperty("why_wrong")
    private String whyWrong;

    @JsonProperty("correct_answer")
    private String correctAnswer;

    @JsonProperty("similar_tip")
    private String similarTip;
}
