package com.example.learning.admin.controller;

import com.example.learning.admin.dto.OverviewVO;
import com.example.learning.admin.dto.TopWrongVO;
import com.example.learning.admin.dto.TrendVO;
import com.example.learning.admin.service.AdminStatsService;
import com.example.learning.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 契约 5.3 统计 /api/admin/stats（需 ROLE_ADMIN）
 */
@RestController
@RequestMapping("/api/admin/stats")
public class AdminStatsController {

    private final AdminStatsService adminStatsService;

    public AdminStatsController(AdminStatsService adminStatsService) {
        this.adminStatsService = adminStatsService;
    }

    /** 5.3.1 看板概览 */
    @GetMapping("/overview")
    public Result<OverviewVO> overview() {
        return Result.ok(adminStatsService.overview());
    }

    /** 5.3.2 注册与答题趋势 */
    @GetMapping("/trend")
    public Result<TrendVO> trend(@RequestParam(defaultValue = "30") int days) {
        return Result.ok(adminStatsService.trend(days));
    }

    /** 5.3.3 高频错题排行 */
    @GetMapping("/top-wrong")
    public Result<List<TopWrongVO>> topWrong(@RequestParam(defaultValue = "10") int limit) {
        return Result.ok(adminStatsService.topWrong(limit));
    }
}
