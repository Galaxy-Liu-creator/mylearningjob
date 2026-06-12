package com.example.learning.question.controller;

import com.example.learning.common.result.Result;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.service.QuestionService;
import com.example.learning.security.SecurityUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 契约 3.6 GET /api/practice/random
 */
@RestController
public class PracticeController {

    private final QuestionService questionService;

    public PracticeController(QuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping("/api/practice/random")
    public Result<List<QuestionDetailVO>> random(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String types,
            @RequestParam(defaultValue = "10") int count) {
        return Result.ok(questionService.random(SecurityUtils.currentUserId(), categoryId, types, count));
    }
}
