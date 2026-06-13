package com.example.learning.question.controller;

import com.example.learning.common.dto.PageQuery;
import com.example.learning.common.result.PageResult;
import com.example.learning.common.result.Result;
import com.example.learning.question.dto.ExplainAnswerRequest;
import com.example.learning.question.dto.ExplanationVO;
import com.example.learning.question.dto.QuestionBriefVO;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.dto.SelfGradeRequest;
import com.example.learning.question.dto.SubmitRequest;
import com.example.learning.question.dto.SubmitResultVO;
import com.example.learning.question.entity.QuestionAiExplanation;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.service.QuestionAiExplanationService;
import com.example.learning.question.service.QuestionService;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 契约 3.2~3.5 题库 /api/questions、/api/records
 */
@RestController
@RequestMapping("/api")
public class QuestionController {

    private final QuestionService questionService;
    private final QuestionAiExplanationService aiExplanationService;

    public QuestionController(QuestionService questionService,
                              QuestionAiExplanationService aiExplanationService) {
        this.questionService = questionService;
        this.aiExplanationService = aiExplanationService;
    }

    /** 3.2 题目列表（brief 分页） */
    @GetMapping("/questions")
    public Result<PageResult<QuestionBriefVO>> list(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) QuestionType type,
            @RequestParam(required = false) Integer difficulty,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "latest") String sort,
            @Valid @ModelAttribute PageQuery pageQuery) {
        return Result.ok(questionService.list(categoryId, type, difficulty, keyword, sort, pageQuery.getPage(), pageQuery.getSize()));
    }

    /** 3.3 题目详情（mode=practice|view，默认 practice） */
    @GetMapping("/questions/{id}")
    public Result<QuestionDetailVO> detail(@PathVariable Long id,
                                           @RequestParam(defaultValue = "practice") String mode) {
        return Result.ok(questionService.detail(SecurityUtils.currentUserId(), id, mode));
    }

    /** 3.4 提交作答 */
    @PostMapping("/questions/{id}/submit")
    public Result<SubmitResultVO> submit(@PathVariable Long id, @Valid @RequestBody SubmitRequest request) {
        return Result.ok(questionService.submit(SecurityUtils.currentUserId(), id, request));
    }

    /** 3.5 大题自评 */
    @PostMapping("/records/{recordId}/self-grade")
    public Result<Void> selfGrade(@PathVariable Long recordId, @Valid @RequestBody SelfGradeRequest request) {
        questionService.selfGrade(SecurityUtils.currentUserId(), recordId, request.correct());
        return Result.ok();
    }

    /** AI答案解析 */
    @PostMapping("/questions/{id}/ai-explanation")
    public Result<ExplanationVO> getAiExplanation(@PathVariable Long id,
                                                    @Valid @RequestBody ExplainAnswerRequest request) {
        QuestionAiExplanation explanation = aiExplanationService.getExplanation(id, request.userAnswer());

        ExplanationVO vo = new ExplanationVO(
                explanation.getId(),
                explanation.getQuestionId(),
                explanation.getUserAnswer(),
                explanation.getCorrectAnswer(),
                aiExplanationService.parseExplanation(explanation)
        );

        return Result.ok(vo);
    }
}
