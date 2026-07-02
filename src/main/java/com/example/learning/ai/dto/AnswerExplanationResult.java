package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * AI答案解析结果结构。
 * 字段以 camelCase 命名：序列化给前端用 camelCase（与前端约定一致）；
 * 反序列化时通过 @JsonAlias 兼容 AI 按提示词输出的 snake_case。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AnswerExplanationResult {

    @JsonAlias("knowledge_points")
    private List<String> knowledgePoints;

    @JsonAlias("solution_steps")
    private List<String> solutionSteps;

    @JsonAlias("why_wrong")
    private String whyWrong;

    @JsonAlias("correct_answer")
    private String correctAnswer;

    @JsonAlias("similar_tip")
    private String similarTip;
}
