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
                4. content_markdown：详尽且忠实于原文的精讲正文（Markdown 格式，小节子标题使用 ### 或 ####）。保留原文中的核心概念解释、原理解析、工作步骤、优缺点对比与公式说明；原文中有对比、分类、参数、评分占比，或 4 项及以上的并列列举（如产品清单、系统列表、历史阶段、特征枚举）时，优先整理成带清晰语义表头的 Markdown 表格，避免把大段并列名词平铺成冗长列表；原文中有代码、命令或伪代码时使用代码块。当某段讲解需要配合原文插图时，请紧跟在对应讲解段落/表格下方单独起一行插入 `[[图:IMG_k]]`（例如 `[[图:IMG_3]]`），让配图渲染在对应的文字位置而非堆在节末；严禁在正文中使用普通 Markdown `![]()` 图片语法，也严禁原样残留 `[文档图片 IMG_k | ...]` 原始解析标签。不要过度删减原文细节，也不要无中生有。
                5. key_points：提炼本节需要牢记的核心知识点（每条简明准确，按原文内容完整列出，建议 3-12 条）。
                6. examples：提取原文中出现的具体示例、代码片段、系统案例或应用场景；原文无示例时输出 []。
                7. worked_examples：如果原文包含例题、计算题、思考分析题或带解答的课堂示例，完整提取到该数组（每项含 title、prompt、solution、answer）；若原文没有例题则输出 []，严禁凭空编造原文不存在的例题。其中 solution 必须按逻辑步骤分条清晰书写（严禁将多步推导或不同时刻合写成一大段话）：优先使用 Markdown 有序列表或分步条目（如 `1. **步骤/时刻**：推导过程`），每步独立成行、步骤间以换行分隔；涉及多种方案/算法对比时分小节列出。
                8. images：资料文本中的 `[文档图片 IMG_k | 第N页 | 宽x高]` 代表该页提取出的真实插图。请严格筛选对理解知识点有直接帮助的教学配图（如架构图、流程图、状态转换图、数据表格图、公式图、实验/界面截图），**严禁引入任何表情包、梗图、Emoji 卡通笑脸/思考/点赞表情、搞笑配图、装饰性小人/封面图、校徽 Logo、二维码或与知识点无直接教学对应关系的图片**（尤其是标注了“疑似装饰/卡通图”或页面仅有情绪性文字的图片，宁缺毋滥）。每张选中的 `IMG_k` 只能归属其页码（`第N页`）真正落在该 block `page_range` 内的单一板块，严禁跨页重复绑定，也严禁编造原文未出现的 asset_key；且在当前 block 的 `content_markdown` 对应段落处插入 `[[图:IMG_k]]`，并在 `images` 数组中登记对应 `asset_key` 与准确中文 `caption`。若本节无重要教学配图则输出 []。
                9. page_range：严格依据原文中的 `=== 第 N 页 ===` 标记填写准确页码范围（如 "6-10" 或 "12"）；若原文无页码标记则填 null。
                10. 输出格式必须严格符合以下 JSON Schema：
                {
                  "subject": "学科名称",
                  "title": "讲义标题",
                  "blocks": [
                    {
                      "title": "板块标题",
                      "summary": "1-2句导读摘要",
                      "content_markdown": "### 小节标题\n\n对应原理讲解段落...\n\n[[图:IMG_1]]\n\n后续讲解段落、表格或代码块",
                      "key_points": ["核心知识点1", "核心知识点2"],
                      "examples": ["具体示例1", "具体示例2"],
                      "worked_examples": [
                        {
                          "title": "例 1.1 标题（可选）",
                          "prompt": "例题题干描述",
                          "solution": "1. **已知条件**：列出题目给定参数与约束。\n2. **逐步推导**：按时间点或逻辑顺序分条计算，每步独立成行。\n3. **结果汇总**：整理中间结果并得出结论。",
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
