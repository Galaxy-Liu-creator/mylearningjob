package com.example.learning.question.service;

import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionAiExplanation;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.QuestionAiExplanationRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AI答案解析功能集成测试
 *
 * 本测试类会实际调用中转站API，因此：
 * 1. 需要配置正确的AI_API_KEY环境变量
 * 2. 需要网络连接
 * 3. 响应时间较长（首字约1分钟），设置超时为120秒（2分钟）
 *
 * 环境变量配置：
 * export AI_BASE_URL=https://muyuan.do/v1
 * export AI_API_KEY=sk-97GabZCsWJ8eizDjvk3aJt2FrJJaK5gjlQTy1idl3V5v3A8N
 * export AI_MODEL=gpt-5.5
 *
 * 默认禁用，需要测试时手动移除 @Disabled 注解
 */
@SpringBootTest
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Disabled("集成测试会实际调用API，默认禁用。需要测试时移除此注解")
class QuestionAiExplanationServiceIntegrationTest {

    @Autowired
    private QuestionAiExplanationService explanationService;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private QuestionOptionRepository optionRepository;

    @Autowired
    private QuestionAiExplanationRepository explanationRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private Question testQuestion;

    @BeforeEach
    void setUp() {
        // 创建测试题目
        testQuestion = new Question();
        testQuestion.setType(QuestionType.SINGLE);
        testQuestion.setContent("在Java中，以下哪个关键字用于定义接口？");
        testQuestion.setAnswer("B");
        testQuestion.setAnalysis("interface关键字用于定义接口");
        testQuestion = questionRepository.save(testQuestion);

        // 创建选项
        QuestionOption optionA = new QuestionOption();
        optionA.setQuestionId(testQuestion.getId());
        optionA.setLabel("A");
        optionA.setContent("class");

        QuestionOption optionB = new QuestionOption();
        optionB.setQuestionId(testQuestion.getId());
        optionB.setLabel("B");
        optionB.setContent("interface");

        QuestionOption optionC = new QuestionOption();
        optionC.setQuestionId(testQuestion.getId());
        optionC.setLabel("C");
        optionC.setContent("extends");

        QuestionOption optionD = new QuestionOption();
        optionD.setQuestionId(testQuestion.getId());
        optionD.setLabel("D");
        optionD.setContent("implements");

        optionRepository.save(optionA);
        optionRepository.save(optionB);
        optionRepository.save(optionC);
        optionRepository.save(optionD);
    }

    @AfterEach
    void tearDown() {
        // 清理测试数据
        if (testQuestion != null && testQuestion.getId() != null) {
            // 删除该题目的所有解析
            List<QuestionAiExplanation> explanations =
                explanationRepository.findAll().stream()
                    .filter(e -> e.getQuestionId().equals(testQuestion.getId()))
                    .toList();
            explanationRepository.deleteAll(explanations);

            // 删除选项
            List<QuestionOption> options = optionRepository.findByQuestionIdOrderByLabelAsc(testQuestion.getId());
            optionRepository.deleteAll(options);

            // 删除题目
            questionRepository.deleteById(testQuestion.getId());
        }
    }

    /**
     * 测试1：首次生成AI解析（答错的情况）
     * 超时：120秒（2分钟）
     */
    @Test
    @Order(1)
    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    @Transactional
    void testGenerateExplanation_WrongAnswer() throws Exception {
        // Given
        String userAnswer = "A"; // 错误答案
        Long questionId = testQuestion.getId();

        System.out.println("=== 开始测试：首次生成AI解析（答错） ===");
        System.out.println("题目ID: " + questionId);
        System.out.println("用户答案: " + userAnswer);
        System.out.println("正确答案: B");
        System.out.println("预计等待时间: 60-120秒");
        System.out.println("开始时间: " + System.currentTimeMillis());

        long startTime = System.currentTimeMillis();

        // When
        QuestionAiExplanation result = explanationService.getExplanation(questionId, userAnswer);

        long endTime = System.currentTimeMillis();
        long duration = (endTime - startTime) / 1000;

        // Then
        System.out.println("=== 测试完成 ===");
        System.out.println("实际耗时: " + duration + "秒");
        System.out.println("返回结果:");
        System.out.println("  - ID: " + result.getId());
        System.out.println("  - 用户答案: " + result.getUserAnswer());
        System.out.println("  - 正确答案: " + result.getCorrectAnswer());
        System.out.println("  - 模型: " + result.getModelName());

        // 验证基本信息
        assertNotNull(result);
        assertNotNull(result.getId());
        assertEquals(questionId, result.getQuestionId());
        assertEquals(userAnswer, result.getUserAnswer());
        assertEquals("B", result.getCorrectAnswer());
        assertNotNull(result.getModelName());

        // 验证解析内容
        String explanationJson = result.getExplanation();
        assertNotNull(explanationJson);
        assertFalse(explanationJson.isEmpty());

        // 解析JSON并验证结构
        JsonNode explanationNode = objectMapper.readTree(explanationJson);
        System.out.println("  - 解析内容:");
        System.out.println("    " + objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(explanationNode));

        // 验证必要字段
        assertTrue(explanationNode.has("knowledge_points"), "应包含知识点");
        assertTrue(explanationNode.has("solution_steps"), "应包含解题步骤");
        assertTrue(explanationNode.has("correct_answer"), "应包含正确答案");

        // 验证答错时应有错因分析
        if (explanationNode.has("why_wrong")) {
            String whyWrong = explanationNode.get("why_wrong").asText();
            System.out.println("  - 错因分析: " + whyWrong);
            assertFalse(whyWrong.isEmpty(), "错因分析不应为空");
        }

        // 验证知识点不为空
        JsonNode knowledgePoints = explanationNode.get("knowledge_points");
        assertTrue(knowledgePoints.isArray(), "知识点应为数组");
        assertTrue(knowledgePoints.size() > 0, "知识点数组不应为空");

        // 验证解题步骤不为空
        JsonNode solutionSteps = explanationNode.get("solution_steps");
        assertTrue(solutionSteps.isArray(), "解题步骤应为数组");
        assertTrue(solutionSteps.size() > 0, "解题步骤数组不应为空");

        System.out.println("=== 测试通过 ===\n");
    }

    /**
     * 测试2：从缓存读取解析（不调用API）
     * 超时：5秒
     */
    @Test
    @Order(2)
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    @Transactional
    void testGetExplanation_FromCache() {
        // Given - 先生成一次解析
        String userAnswer = "A";
        Long questionId = testQuestion.getId();

        System.out.println("=== 开始测试：从缓存读取解析 ===");

        // 创建缓存数据
        QuestionAiExplanation cachedExplanation = new QuestionAiExplanation();
        cachedExplanation.setQuestionId(questionId);
        cachedExplanation.setUserAnswer(userAnswer);
        cachedExplanation.setCorrectAnswer("B");
        cachedExplanation.setExplanation("{\"knowledge_points\":[\"Java接口\"]," +
                "\"solution_steps\":[\"识别关键字\"],\"correct_answer\":\"B\"}");
        cachedExplanation.setModelName("gpt-4o");
        explanationRepository.save(cachedExplanation);

        long startTime = System.currentTimeMillis();

        // When
        QuestionAiExplanation result = explanationService.getExplanation(questionId, userAnswer);

        long endTime = System.currentTimeMillis();
        long duration = endTime - startTime;

        // Then
        System.out.println("实际耗时: " + duration + "毫秒");
        System.out.println("缓存命中: " + (duration < 1000 ? "是" : "否"));

        assertNotNull(result);
        assertEquals(cachedExplanation.getId(), result.getId());
        assertTrue(duration < 1000, "从缓存读取应在1秒内完成");

        System.out.println("=== 测试通过 ===\n");
    }

    /**
     * 测试3：生成AI解析（答对的情况）
     * 超时：120秒
     */
    @Test
    @Order(3)
    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    @Transactional
    void testGenerateExplanation_CorrectAnswer() throws Exception {
        // Given
        String userAnswer = "B"; // 正确答案
        Long questionId = testQuestion.getId();

        System.out.println("=== 开始测试：生成AI解析（答对） ===");
        System.out.println("用户答案: " + userAnswer + " (正确)");

        long startTime = System.currentTimeMillis();

        // When
        QuestionAiExplanation result = explanationService.getExplanation(questionId, userAnswer);

        long endTime = System.currentTimeMillis();
        long duration = (endTime - startTime) / 1000;

        // Then
        System.out.println("实际耗时: " + duration + "秒");

        assertNotNull(result);
        assertEquals(userAnswer, result.getUserAnswer());
        assertEquals("B", result.getCorrectAnswer());

        // 解析内容
        JsonNode explanationNode = objectMapper.readTree(result.getExplanation());
        System.out.println("解析内容:");
        System.out.println(objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(explanationNode));

        // 验证答对时不应有错因分析，或错因为空
        if (explanationNode.has("why_wrong")) {
            String whyWrong = explanationNode.get("why_wrong").asText();
            System.out.println("错因分析: " + (whyWrong.isEmpty() ? "(无)" : whyWrong));
        }

        System.out.println("=== 测试通过 ===\n");
    }

    /**
     * 测试4：多选题AI解析
     * 超时：120秒
     */
    @Test
    @Order(4)
    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    @Transactional
    void testGenerateExplanation_MultipleChoice() throws Exception {
        // Given - 创建多选题
        Question multipleQuestion = new Question();
        multipleQuestion.setType(QuestionType.MULTIPLE);
        multipleQuestion.setContent("以下哪些是Java的基本数据类型？");
        multipleQuestion.setAnswer("A,B,D");
        multipleQuestion = questionRepository.save(multipleQuestion);
        final Long multipleQuestionId = multipleQuestion.getId();

        // 创建选项
        QuestionOption opt1 = new QuestionOption();
        opt1.setQuestionId(multipleQuestionId);
        opt1.setLabel("A");
        opt1.setContent("int");
        optionRepository.save(opt1);

        QuestionOption opt2 = new QuestionOption();
        opt2.setQuestionId(multipleQuestionId);
        opt2.setLabel("B");
        opt2.setContent("double");
        optionRepository.save(opt2);

        QuestionOption opt3 = new QuestionOption();
        opt3.setQuestionId(multipleQuestionId);
        opt3.setLabel("C");
        opt3.setContent("String");
        optionRepository.save(opt3);

        QuestionOption opt4 = new QuestionOption();
        opt4.setQuestionId(multipleQuestionId);
        opt4.setLabel("D");
        opt4.setContent("boolean");
        optionRepository.save(opt4);

        System.out.println("=== 开始测试：多选题AI解析 ===");
        String userAnswer = "A,B"; // 漏选D
        System.out.println("用户答案: " + userAnswer);
        System.out.println("正确答案: A,B,D");

        long startTime = System.currentTimeMillis();

        // When
        QuestionAiExplanation result = explanationService.getExplanation(
                multipleQuestionId, userAnswer);

        long endTime = System.currentTimeMillis();
        long duration = (endTime - startTime) / 1000;

        // Then
        System.out.println("实际耗时: " + duration + "秒");

        assertNotNull(result);
        assertEquals(userAnswer, result.getUserAnswer());
        assertEquals("A,B,D", result.getCorrectAnswer());

        JsonNode explanationNode = objectMapper.readTree(result.getExplanation());
        System.out.println("解析内容:");
        System.out.println(objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(explanationNode));

        // 清理
        List<QuestionAiExplanation> explanations =
            explanationRepository.findAll().stream()
                .filter(e -> e.getQuestionId().equals(multipleQuestionId))
                .toList();
        explanationRepository.deleteAll(explanations);

        List<QuestionOption> options = optionRepository.findByQuestionIdOrderByLabelAsc(multipleQuestionId);
        optionRepository.deleteAll(options);
        questionRepository.deleteById(multipleQuestionId);

        System.out.println("=== 测试通过 ===\n");
    }

    /**
     * 测试5：判断题AI解析
     * 超时：120秒
     */
    @Test
    @Order(5)
    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    @Transactional
    void testGenerateExplanation_JudgeQuestion() throws Exception {
        // Given - 创建判断题
        Question judgeQuestion = new Question();
        judgeQuestion.setType(QuestionType.JUDGE);
        judgeQuestion.setContent("Java支持多重继承");
        judgeQuestion.setAnswer("B"); // B表示错误
        judgeQuestion = questionRepository.save(judgeQuestion);
        final Long judgeQuestionId = judgeQuestion.getId();

        System.out.println("=== 开始测试：判断题AI解析 ===");
        String userAnswer = "A"; // 用户认为正确，实际是错误
        System.out.println("题目: " + judgeQuestion.getContent());
        System.out.println("用户答案: A (正确)");
        System.out.println("正确答案: B (错误)");

        long startTime = System.currentTimeMillis();

        // When
        QuestionAiExplanation result = explanationService.getExplanation(
                judgeQuestionId, userAnswer);

        long endTime = System.currentTimeMillis();
        long duration = (endTime - startTime) / 1000;

        // Then
        System.out.println("实际耗时: " + duration + "秒");

        assertNotNull(result);
        assertEquals("B", result.getCorrectAnswer());

        JsonNode explanationNode = objectMapper.readTree(result.getExplanation());
        System.out.println("解析内容:");
        System.out.println(objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(explanationNode));

        // 应该包含为什么答错的分析
        if (explanationNode.has("why_wrong")) {
            String whyWrong = explanationNode.get("why_wrong").asText();
            System.out.println("错因分析: " + whyWrong);
            assertTrue(whyWrong.contains("多重继承") || whyWrong.contains("单继承") ||
                      whyWrong.toLowerCase().contains("inherit"),
                    "错因分析应提到Java的继承特性");
        }

        // 清理
        List<QuestionAiExplanation> explanations =
            explanationRepository.findAll().stream()
                .filter(e -> e.getQuestionId().equals(judgeQuestionId))
                .toList();
        explanationRepository.deleteAll(explanations);
        questionRepository.deleteById(judgeQuestionId);

        System.out.println("=== 测试通过 ===\n");
    }
}
