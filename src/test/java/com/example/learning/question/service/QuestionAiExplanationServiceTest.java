package com.example.learning.question.service;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.AnswerExplanationResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionAiExplanation;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.QuestionAiExplanationRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * QuestionAiExplanationService 单元测试
 * 重点测试AI答案解析功能
 *
 * 注意：由于使用中转站API，响应时间较长（首字约1分钟）
 * 测试超时设置为2分钟
 */
@ExtendWith(MockitoExtension.class)
class QuestionAiExplanationServiceTest {

    @Mock
    private QuestionAiExplanationRepository explanationRepository;

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private QuestionOptionRepository optionRepository;

    @Mock
    private AiExtractionService aiExtractionService;

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private AiProperties aiProperties;

    @InjectMocks
    private QuestionAiExplanationService explanationService;

    private Question testQuestion;
    private QuestionAiExplanation testExplanation;

    @BeforeEach
    void setUp() {
        // 准备测试数据
        testQuestion = new Question();
        testQuestion.setId(1L);
        testQuestion.setType(QuestionType.SINGLE);
        testQuestion.setContent("以下哪个选项是Java的访问修饰符？");
        testQuestion.setAnswer("C");
        testQuestion.setAnalysis("Java有四种访问修饰符：public、protected、default、private");

        testExplanation = new QuestionAiExplanation();
        testExplanation.setId(1L);
        testExplanation.setQuestionId(1L);
        testExplanation.setUserAnswer("A");
        testExplanation.setCorrectAnswer("C");
        testExplanation.setExplanation("{\"knowledge_points\":[\"Java访问修饰符\",\"封装性\"]," +
                "\"solution_steps\":[\"识别四种访问修饰符\",\"理解各自作用域\",\"选择正确答案\"]," +
                "\"why_wrong\":\"选项A不是Java的访问修饰符\",\"correct_answer\":\"C\"," +
                "\"similar_tip\":\"注意区分访问修饰符和其他关键字\"}");
        testExplanation.setModelName("gpt-5.5");

        lenient().when(aiProperties.getModel()).thenReturn("gpt-5.5");

    }

    /**
     * 测试：题目不存在时应抛出异常
     */
    @Test
    void testGetExplanation_QuestionNotFound() {
        // Given
        when(questionRepository.findById(999L)).thenReturn(Optional.empty());

        // When & Then
        assertThrows(BusinessException.class, () ->
                explanationService.getExplanation(999L, "A")
        );
    }

    /**
     * 测试：从缓存获取已有的解析
     */
    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    void testGetExplanation_FromCache() {
        // Given
        when(questionRepository.findById(1L)).thenReturn(Optional.of(testQuestion));
        when(explanationRepository.findByQuestionIdAndUserAnswer(1L, "A"))
                .thenReturn(Optional.of(testExplanation));

        // When
        QuestionAiExplanation result = explanationService.getExplanation(1L, "A");

        // Then
        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("A", result.getUserAnswer());
        assertEquals("C", result.getCorrectAnswer());
        verify(aiExtractionService, never()).explainAnswer(any(), any(), any(), any());
    }

    /**
     * 测试：生成新的AI解析（模拟，不实际调用API）
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void testGetExplanation_GenerateNew_Mock() throws Exception {
        // Given
        when(questionRepository.findById(1L)).thenReturn(Optional.of(testQuestion));
        when(explanationRepository.findByQuestionIdAndUserAnswer(1L, "B"))
                .thenReturn(Optional.empty());

        // 准备选项
        QuestionOption optionA = new QuestionOption();
        optionA.setLabel("A");
        optionA.setContent("final");

        QuestionOption optionB = new QuestionOption();
        optionB.setLabel("B");
        optionB.setContent("static");

        QuestionOption optionC = new QuestionOption();
        optionC.setLabel("C");
        optionC.setContent("private");

        when(optionRepository.findByQuestionIdOrderByLabelAsc(1L))
                .thenReturn(Arrays.asList(optionA, optionB, optionC));

        // Mock AI服务返回 AnswerExplanationResult 对象
        AnswerExplanationResult mockResult = new AnswerExplanationResult();
        mockResult.setKnowledgePoints(Arrays.asList("Java访问修饰符", "封装性"));
        mockResult.setSolutionSteps(Arrays.asList("识别访问修饰符", "理解作用域", "选择正确答案"));
        mockResult.setWhyWrong("static是修饰符但不是访问修饰符");
        mockResult.setCorrectAnswer("C");
        mockResult.setSimilarTip("注意区分访问修饰符和其他修饰符");

        String mockAiResponse = "{\"knowledge_points\":[\"Java访问修饰符\",\"封装性\"]," +
                "\"solution_steps\":[\"识别访问修饰符\",\"理解作用域\",\"选择正确答案\"]," +
                "\"why_wrong\":\"static是修饰符但不是访问修饰符\"," +
                "\"correct_answer\":\"C\"," +
                "\"similar_tip\":\"注意区分访问修饰符和其他修饰符\"}";

        when(aiExtractionService.explainAnswer(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(mockResult);
        when(objectMapper.writeValueAsString(any())).thenReturn(mockAiResponse);
        when(explanationRepository.save(any(QuestionAiExplanation.class)))
                .thenReturn(testExplanation);

        // When
        QuestionAiExplanation result = explanationService.getExplanation(1L, "B");

        // Then
        assertNotNull(result);
        verify(aiExtractionService, times(1))
                .explainAnswer(anyString(), anyString(), anyString(), anyString());
        verify(explanationRepository, times(1)).save(any(QuestionAiExplanation.class));
    }

    /**
     * 测试：处理不同题型（多选题）
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void testGetExplanation_MultipleChoice() throws Exception {
        // Given
        testQuestion.setType(QuestionType.MULTIPLE);
        testQuestion.setContent("以下哪些是Java的基本数据类型？");
        testQuestion.setAnswer("A,B,C");

        when(questionRepository.findById(1L)).thenReturn(Optional.of(testQuestion));
        when(explanationRepository.findByQuestionIdAndUserAnswer(1L, "A,B"))
                .thenReturn(Optional.empty());

        QuestionOption optionA = new QuestionOption();
        optionA.setLabel("A");
        optionA.setContent("int");

        QuestionOption optionB = new QuestionOption();
        optionB.setLabel("B");
        optionB.setContent("double");

        when(optionRepository.findByQuestionIdOrderByLabelAsc(1L))
                .thenReturn(Arrays.asList(optionA, optionB));

        AnswerExplanationResult mockResult = new AnswerExplanationResult();
        mockResult.setKnowledgePoints(Arrays.asList("Java基本数据类型"));
        mockResult.setSolutionSteps(Arrays.asList("识别基本类型"));
        mockResult.setCorrectAnswer("A,B,C");

        String mockAiResponse = "{\"knowledge_points\":[],\"solution_steps\":[],\"correct_answer\":\"A,B,C\"}";
        when(aiExtractionService.explainAnswer(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(mockResult);
        when(objectMapper.writeValueAsString(any())).thenReturn(mockAiResponse);
        when(explanationRepository.save(any(QuestionAiExplanation.class)))
                .thenReturn(testExplanation);

        // When
        QuestionAiExplanation result = explanationService.getExplanation(1L, "A,B");

        // Then
        assertNotNull(result);
        verify(aiExtractionService, times(1))
                .explainAnswer(anyString(), anyString(), anyString(), anyString());
    }

    /**
     * 测试：处理判断题
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void testGetExplanation_JudgeQuestion() throws Exception {
        // Given
        testQuestion.setType(QuestionType.JUDGE);
        testQuestion.setContent("Java是面向对象的编程语言");
        testQuestion.setAnswer("A");

        when(questionRepository.findById(1L)).thenReturn(Optional.of(testQuestion));
        when(explanationRepository.findByQuestionIdAndUserAnswer(1L, "B"))
                .thenReturn(Optional.empty());

        AnswerExplanationResult mockResult = new AnswerExplanationResult();
        mockResult.setKnowledgePoints(Arrays.asList("Java特性"));
        mockResult.setSolutionSteps(Arrays.asList("理解OOP"));
        mockResult.setCorrectAnswer("A");

        String mockAiResponse = "{\"knowledge_points\":[\"Java特性\"],\"solution_steps\":[\"理解OOP\"],\"correct_answer\":\"A\"}";
        when(aiExtractionService.explainAnswer(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(mockResult);
        when(objectMapper.writeValueAsString(any())).thenReturn(mockAiResponse);
        when(explanationRepository.save(any(QuestionAiExplanation.class)))
                .thenReturn(testExplanation);

        // When
        QuestionAiExplanation result = explanationService.getExplanation(1L, "B");

        // Then
        assertNotNull(result);
        verify(aiExtractionService, times(1))
                .explainAnswer(
                        contains("Java是面向对象的编程语言"),
                        contains("A. 正确"),
                        eq("B"),
                        eq("A")
                );
    }

    /**
     * 测试：AI服务异常处理
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void testGetExplanation_AiServiceError() {
        // Given
        when(questionRepository.findById(1L)).thenReturn(Optional.of(testQuestion));
        when(explanationRepository.findByQuestionIdAndUserAnswer(1L, "D"))
                .thenReturn(Optional.empty());
        when(optionRepository.findByQuestionIdOrderByLabelAsc(1L))
                .thenReturn(Arrays.asList());

        when(aiExtractionService.explainAnswer(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("API调用失败"));

        // When & Then
        assertThrows(RuntimeException.class, () ->
                explanationService.getExplanation(1L, "D")
        );
    }

    /**
     * 测试：解析结果序列化失败
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void testGetExplanation_SerializationError() throws Exception {
        // Given
        when(questionRepository.findById(1L)).thenReturn(Optional.of(testQuestion));
        when(explanationRepository.findByQuestionIdAndUserAnswer(1L, "E"))
                .thenReturn(Optional.empty());
        when(optionRepository.findByQuestionIdOrderByLabelAsc(1L))
                .thenReturn(Arrays.asList());

        AnswerExplanationResult mockResult = new AnswerExplanationResult();
        when(aiExtractionService.explainAnswer(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(mockResult);
        when(objectMapper.writeValueAsString(any()))
                .thenThrow(new com.fasterxml.jackson.core.JsonProcessingException("序列化失败") {});

        // When & Then
        assertThrows(BusinessException.class, () ->
                explanationService.getExplanation(1L, "E")
        );
    }
}
