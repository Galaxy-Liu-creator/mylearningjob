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
     * 从富文本（含真实页码与 [文档图片 IMG_k ...] 占位标记）中整理详尽的学习讲义资源：
     * 包含精讲 Markdown、关键知识点、实例、典型例题及重要配图关联。
     */
    public LearningResourceExtractionResult extractLearningResource(String text, String subject) {
        String systemPrompt = """
                你是专业课程讲义整理助手。请将上传的教学资料忠实、详尽地整理成结构清晰的精读讲义（不是简略提纲），方便学生深入理解与复习。

                要求：
                1. 只输出合法 JSON，不要输出任何额外说明文字。
                2. 每个知识板块（block）包含：title、summary、content_markdown、key_points、examples、worked_examples、images、page_range。
                3. summary：1-2 句导读摘要，概括本节主旨。
                4. content_markdown：详尽且忠实于原文的精讲正文（Markdown 格式，小节子标题使用 ### 或 ####）。保留原文中的核心概念解释、原理解析、工作步骤、优缺点对比与公式说明；原文中有对比、分类、参数、评分占比，或 4 项及以上的并列列举（如产品清单、系统列表、历史阶段、特征枚举）时，优先整理成带清晰语义表头的 Markdown 表格，避免把大段并列名词平铺成冗长列表；原文中有代码、命令或伪代码时使用代码块；切勿将 `[文档图片 IMG_k ...]` 占位标记原样写入正文（配图统一放在 images 数组中）。不要过度删减原文细节，也不要无中生有。
                5. key_points：提炼本节需要牢记的核心知识点（每条简明准确，按原文内容完整列出，建议 3-12 条）。
                6. examples：提取原文中出现的具体示例、代码片段、系统案例或应用场景；原文无示例时输出 []。
                7. worked_examples：如果原文包含例题、计算题、思考分析题或带解答的课堂示例，完整提取到该数组（每项含 title、prompt、solution、answer）；若原文没有例题则输出 []，严禁凭空编造原文不存在的例题。
                8. images：资料文本中的 `[文档图片 IMG_k | 第N页 | 宽x高]` 代表该页提取出的真实插图。请筛选对理解知识点有帮助的重要配图（如架构图、流程图、状态转换图、数据表格图、公式图、实验/界面截图），跳过纯装饰性封面图或无关配图，并在对应 block 的 images 中引用其准确的 `asset_key`（如 "IMG_3"），结合该页文字撰写简洁准确的中文 `caption`；严禁编造原文未出现的 asset_key。若本节无重要配图则输出 []。
                9. page_range：严格依据原文中的 `=== 第 N 页 ===` 标记填写准确页码范围（如 "6-10" 或 "12"）；若原文无页码标记则填 null。
                10. 输出格式必须严格符合以下 JSON Schema：
                {
                  "subject": "学科名称",
                  "title": "讲义标题",
                  "blocks": [
                    {
                      "title": "板块标题",
                      "summary": "1-2句导读摘要",
                      "content_markdown": "详尽的原理讲解，支持 Markdown 分段、表格与代码块",
                      "key_points": ["核心知识点1", "核心知识点2"],
                      "examples": ["具体示例1", "具体示例2"],
                      "worked_examples": [
                        {
                          "title": "例 1.1 标题（可选）",
                          "prompt": "例题题干描述",
                          "solution": "详细解题分析与步骤",
                          "answer": "最终答案或结论（可选）"
                        }
                      ],
                      "images": [
                        {
                          "asset_key": "IMG_1",
                          "caption": "简明准确的中文图注"
                        }
                      ],
                      "page_range": "1-5"
                    }
                  ]
                }
                """;

        String userPrompt = String.format("学科：%s\n\n资料文本：\n%s", subject, text);

        log.info("开始AI学习资源深度提炼, 文本长度={}", text.length());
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
