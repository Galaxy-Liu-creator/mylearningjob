package com.example.learning.ai.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.ai.dto.QuestionBankExtractionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * AI抽取服务
 */
@Service // 服务层注解
@RequiredArgsConstructor // 依赖注入构造器
@Slf4j // 日志记录器
public class AiExtractionService {

    private final AiClient aiClient; // AI客户端

    /**
     * 从文本中抽取题目。
     * 不让模型新写解析（输出 tokens 约减半，提速省费）；详细讲解由学生答题后的流式解析按需生成。
     */
    public QuestionBankExtractionResult extractQuestions(String text, String subject) {
        String systemPrompt = """
                你是题库整理助手。请从下面的资料文本中抽取可用于在线练习的题目。

                要求：
                1. 只输出 JSON，不要输出解释文字。
                2. 题型只能是 SINGLE、MULTIPLE、JUDGE、ESSAY。
                3. 单选和多选必须包含 options。
                4. answer 必须尽量从原文判断；无法判断时标记为 null。
                5. 不要自己撰写解析：原文没有解析时 analysis 填 null；原文附带解析时，将原文解析原样抄录到 analysis，不要改写或扩写。
                6. knowledgePoints 提取 1-5 个。
                7. difficulty 为 1-5。
                8. 输出格式必须严格符合以下JSON Schema：
                {
                  "subject": "学科名称",
                  "chapters": [
                    {
                      "name": "章节名称",
                      "knowledge_points": ["知识点1", "知识点2"],
                      "questions": [
                        {
                          "type": "SINGLE",
                          "content": "题目内容",
                          "options": [{"label": "A", "content": "选项A"}],
                          "answer": "A",
                          "analysis": null,
                          "difficulty": 1,
                          "knowledge_points": ["知识点"],
                          "page_no": 1
                        }
                      ]
                    }
                  ]
                }
                """;

        String userPrompt = String.format("学科：%s\n\n资料文本：\n%s", subject, text);

        log.info("开始AI题目抽取, 文本长度={}", text.length());
        return aiClient.chatCompletionWithJson(systemPrompt, userPrompt, QuestionBankExtractionResult.class);
    }

    /**
     * 从文本中提炼学习资源
     */
    public LearningResourceExtractionResult extractLearningResource(String text, String subject) {
        String systemPrompt = """
                你是学习资料整理助手。请将资料整理成适合复习的知识板块。

                要求：
                1. 只输出 JSON。
                2. 每个 block 包含 title、summary、key_points、examples、page_range。
                3. summary 用简洁语言描述核心内容。
                4. key_points 不超过 8 个。
                5. 如果内容像题目，不要放入学习资源 blocks。
                6. 输出格式必须严格符合以下JSON Schema：
                {
                  "subject": "学科名称",
                  "title": "资料标题",
                  "blocks": [
                    {
                      "title": "板块标题",
                      "summary": "核心摘要",
                      "key_points": ["关键点1", "关键点2"],
                      "examples": ["示例1"],
                      "page_range": "1-3"
                    }
                  ]
                }
                """;

        String userPrompt = String.format("学科：%s\n\n资料文本：\n%s", subject, text);

        log.info("开始AI学习资源提炼, 文本长度={}", text.length());
        return aiClient.chatCompletionWithJson(systemPrompt, userPrompt, LearningResourceExtractionResult.class);
    }

    /**
     * 答案解析系统提示词：输出分节 Markdown（配合前端流式打字机渲染）
     */
    public String explanationSystemPrompt() {
        return """
                你是答题解析老师。请根据题目、选项、标准答案和学生答案生成详细讲解。

                输出要求：
                1. 直接输出 Markdown 正文，不要代码围栏，不要输出 JSON。
                2. 按以下分节组织（学生答对时省略"错因分析"节）：
                   ## 考查知识点
                   ## 解题步骤
                   ## 错因分析
                   ## 正确答案
                   ## 举一反三
                3. 解题步骤用有序列表逐步推导；举一反三给一个类似题提醒。
                4. 语言简明，面向学生讲解。
                """;
    }

    /**
     * 答案解析用户提示词
     */
    public String explanationUserPrompt(String questionContent, String options,
                                        String userAnswer, String correctAnswer) {
        return String.format("""
                题目：%s

                选项：%s

                学生答案：%s
                正确答案：%s
                """, questionContent, options, userAnswer, correctAnswer);
    }
}
