package com.example.learning.review.controller;

import com.example.learning.common.result.Result;
import com.example.learning.review.dto.DueCountVO;
import com.example.learning.review.dto.GradeRequest;
import com.example.learning.review.dto.ReviewCardVO;
import com.example.learning.review.service.ReviewService;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * SM-2 间隔重复复习 /api/review
 */
@RestController
@RequestMapping("/api/review")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    /** 今日复习队列（含逾期），题目为 practice 模式（不含答案） */
    @GetMapping("/today")
    public Result<List<ReviewCardVO>> today() {
        return Result.ok(reviewService.todayCards(SecurityUtils.currentUserId()));
    }

    /** 未来 days 天（含今天）到期分布，days 钳制到 [1,30] */
    @GetMapping("/upcoming")
    public Result<List<DueCountVO>> upcoming(@RequestParam(defaultValue = "7") int days) {
        int clamped = Math.max(1, Math.min(30, days));
        return Result.ok(reviewService.upcoming(SecurityUtils.currentUserId(), clamped));
    }

    /** 复习评分（quality 1-5）：SM-2 计算下次到期日 */
    @PostMapping("/{cardId}/grade")
    public Result<Void> grade(@PathVariable Long cardId, @Valid @RequestBody GradeRequest request) {
        reviewService.gradeCard(SecurityUtils.currentUserId(), cardId, request.quality());
        return Result.ok();
    }
}
