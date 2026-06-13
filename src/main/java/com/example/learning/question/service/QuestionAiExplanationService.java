package com.example.learning.question.service;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.AnswerExplanationResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionAiExplanation;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.repository.QuestionAiExplanationRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 题目AI解析服务
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class QuestionAiExplanationService {

    private final QuestionAiExplanationRepository explanationRepository;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final AiExtractionService aiExtractionService;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;

    /**
     * 获取题目的AI解析
     * 优先从缓存读取，缓存不存在时调用AI生成
     */
    @Transactional
    public QuestionAiExplanation getExplanation(Long questionId, String userAnswer) {
        // 查询题目
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUESTION_NOT_FOUND));

        // 尝试从缓存获取
        Optional<QuestionAiExplanation> cached = explanationRepository
                .findByQuestionIdAndUserAnswer(questionId, userAnswer);

        if (cached.isPresent()) {
            log.debug("使用缓存的AI解析, questionId={}", questionId);
            return cached.get();
        }

        // 生成新的解析
        return generateExplanation(question, userAnswer);
    }

    /**
     * 生成AI解析
     */
    private QuestionAiExplanation generateExplanation(Question question, String userAnswer) {
        // 构建选项文本
        String optionsText = buildOptionsText(question);

        // 调用AI服务
        AnswerExplanationResult aiResult = aiExtractionService.explainAnswer(
                question.getContent(),
                optionsText,
                userAnswer,
                question.getAnswer()
        );

        // 将结果序列化为JSON保存
        try {
            String explanationJson = objectMapper.writeValueAsString(aiResult);

            QuestionAiExplanation explanation = new QuestionAiExplanation();
            explanation.setQuestionId(question.getId());
            explanation.setUserAnswer(userAnswer);
            explanation.setCorrectAnswer(question.getAnswer());
            explanation.setExplanation(explanationJson);
            explanation.setModelName(aiProperties.getModel());

            explanation = explanationRepository.save(explanation);
            log.info("AI解析生成成功, questionId={}, explanationId={}", question.getId(), explanation.getId());

            return explanation;
        } catch (JsonProcessingException e) {
            log.error("序列化AI解析结果失败", e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "生成解析失败");
        }
    }

    /**
     * 构建选项文本
     */
    private String buildOptionsText(Question question) {
        switch (question.getType()) {
            case SINGLE, MULTIPLE -> {
                List<QuestionOption> options = optionRepository.findByQuestionIdOrderByLabelAsc(question.getId());
                return options.stream()
                        .map(opt -> opt.getLabel() + ". " + opt.getContent())
                        .collect(Collectors.joining("\n"));
            }
            case JUDGE -> {
                return "A. 正确\nB. 错误";
            }
            default -> {
                return "";
            }
        }
    }

    /**
     * 解析AI解析结果
     */
    public AnswerExplanationResult parseExplanation(QuestionAiExplanation explanation) {
        try {
            return objectMapper.readValue(explanation.getExplanation(), AnswerExplanationResult.class);
        } catch (JsonProcessingException e) {
            log.error("解析AI解析结果失败", e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "解析结果格式错误");
        }
    }
}
