package com.example.learning.question.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.ai.service.UserAiConfigService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionAiExplanation;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.repository.QuestionAiExplanationRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 题目AI解析服务（流式）。
 * 解析以分节 Markdown 形式流式生成（SSE 透传给前端打字机渲染），
 * 完整文本按 questionId+userAnswer 做 DB 级缓存；
 * 历史遗留的 JSON 格式缓存行（首字符 '{'）视为未命中，重新生成后原行覆盖。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class QuestionAiExplanationService {

    private final QuestionAiExplanationRepository explanationRepository;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final AiExtractionService aiExtractionService;
    private final AiClient aiClient;
    private final UserAiConfigService userAiConfigService;

    /**
     * 流式获取题目AI解析。
     * 严禁未配置个人密钥时回退使用服务端 .env 密钥。
     * 事件序列：缓存命中 → cached + done；未命中 → delta*n + done；异常 → error。
     */
    public Flux<ServerSentEvent<String>> streamExplanation(Long userId, Long questionId, String userAnswer) {
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUESTION_NOT_FOUND));

        final AiCallTarget target;
        try {
            target = userAiConfigService.requireActiveTarget(userId);
        } catch (BusinessException e) {
            return Flux.just(sse("error", e.getMessage()));
        }

        Optional<QuestionAiExplanation> cached = explanationRepository
                .findByQuestionIdAndUserAnswer(questionId, userAnswer);

        if (cached.isPresent() && isMarkdown(cached.get().getExplanation())) {
            log.debug("使用缓存的AI解析, questionId={}", questionId);
            return Flux.just(sse("cached", cached.get().getExplanation()), sse("done", ""));
        }

        StringBuilder full = new StringBuilder();
        return aiClient.chatCompletionStream(
                        target,
                        aiExtractionService.explanationSystemPrompt(),
                        aiExtractionService.explanationUserPrompt(
                                question.getContent(), buildOptionsText(question),
                                userAnswer, question.getAnswer()))
                .doOnNext(full::append)
                .map(delta -> sse("delta", delta))
                .concatWith(Mono.fromCallable(() -> {
                    saveExplanation(question, userAnswer, cached.orElse(null), full.toString(), target.model());
                    return sse("done", "");
                }))
                .onErrorResume(e -> {
                    log.error("AI解析流式生成失败, questionId={}", questionId, e);
                    return Flux.just(sse("error", e.getMessage() == null ? "AI服务调用失败" : e.getMessage()));
                });
    }

    /** 旧缓存为 JSON（结构化时代遗留），只有 Markdown 格式才算命中 */
    private boolean isMarkdown(String explanation) {
        return explanation != null && !explanation.isBlank() && !explanation.trim().startsWith("{");
    }

    private void saveExplanation(Question question, String userAnswer,
                                 QuestionAiExplanation existing, String markdown, String modelName) {
        if (markdown.isBlank()) {
            log.warn("AI解析生成为空，不落缓存, questionId={}", question.getId());
            return;
        }
        QuestionAiExplanation explanation = existing != null ? existing : new QuestionAiExplanation();
        explanation.setQuestionId(question.getId());
        explanation.setUserAnswer(userAnswer);
        explanation.setCorrectAnswer(question.getAnswer());
        explanation.setExplanation(markdown);
        explanation.setModelName(modelName);
        explanationRepository.save(explanation);
        log.info("AI解析生成成功并缓存, questionId={}, 长度={}", question.getId(), markdown.length());
    }

    private ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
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
}
