package com.example.learning.study.controller;

import com.example.learning.common.dto.PageQuery;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.PageResult;
import com.example.learning.common.result.Result;
import com.example.learning.security.SecurityUtils;
import com.example.learning.study.dto.AnswerRecordItemVO;
import com.example.learning.study.dto.FavoriteItemVO;
import com.example.learning.study.dto.RecordSetGroupVO;
import com.example.learning.study.dto.ResourceReadSummaryVO;
import com.example.learning.study.dto.StudyStatsVO;
import com.example.learning.study.dto.WrongQuestionItemVO;
import com.example.learning.study.dto.WrongSetGroupVO;
import com.example.learning.study.service.StudyService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 契约 4. 学习 /api/study
 */
@RestController
@RequestMapping("/api/study")
public class StudyController {

    private final StudyService studyService;

    public StudyController(StudyService studyService) {
        this.studyService = studyService;
    }

    /** 4.1 收藏（幂等） */
    @PostMapping("/favorites/{questionId}")
    public Result<Void> addFavorite(@PathVariable Long questionId) {
        studyService.addFavorite(SecurityUtils.currentUserId(), questionId);
        return Result.ok();
    }

    /** 4.2 取消收藏 */
    @DeleteMapping("/favorites/{questionId}")
    public Result<Void> removeFavorite(@PathVariable Long questionId) {
        studyService.removeFavorite(SecurityUtils.currentUserId(), questionId);
        return Result.ok();
    }

    /** 4.3 我的收藏 */
    @GetMapping("/favorites")
    public Result<PageResult<FavoriteItemVO>> favorites(@Valid @ModelAttribute PageQuery pageQuery) {
        return Result.ok(studyService.favorites(SecurityUtils.currentUserId(), pageQuery.getPage(), pageQuery.getSize()));
    }

    /** 4.4 错题本 */
    @GetMapping("/wrong-questions")
    public Result<PageResult<WrongQuestionItemVO>> wrongQuestions(
            @Valid @ModelAttribute PageQuery pageQuery,
            @RequestParam(required = false, defaultValue = "recent") String sort,
            @RequestParam(required = false) Integer resolved,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) Long taskId,
            @RequestParam(required = false, defaultValue = "false") boolean ungrouped) {
        return Result.ok(studyService.wrongQuestions(SecurityUtils.currentUserId(),
                pageQuery.getPage(), pageQuery.getSize(), sort, resolved, subjectId, taskId, ungrouped));
    }

    /** 4.4b 错题本按套题分组汇总 */
    @GetMapping("/wrong-questions/sets")
    public Result<List<WrongSetGroupVO>> wrongSets(
            @RequestParam(required = false) Integer resolved,
            @RequestParam(required = false) Long subjectId) {
        return Result.ok(studyService.wrongSets(SecurityUtils.currentUserId(), resolved, subjectId));
    }

    /** 4.5 移出错题本 */
    @DeleteMapping("/wrong-questions/{questionId}")
    public Result<Void> removeWrongQuestion(@PathVariable Long questionId) {
        studyService.removeWrongQuestion(SecurityUtils.currentUserId(), questionId);
        return Result.ok();
    }

    /** 4.6 答题历史 */
    @GetMapping("/records")
    public Result<PageResult<AnswerRecordItemVO>> records(
            @Valid @ModelAttribute PageQuery pageQuery,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) Long taskId,
            @RequestParam(required = false, defaultValue = "false") boolean ungrouped) {
        return Result.ok(studyService.records(SecurityUtils.currentUserId(),
                pageQuery.getPage(), pageQuery.getSize(), subjectId, taskId, ungrouped));
    }

    /** 4.6b 答题历史按套题分组汇总 */
    @GetMapping("/records/sets")
    public Result<List<RecordSetGroupVO>> recordSets(
            @RequestParam(required = false) Long subjectId) {
        return Result.ok(studyService.recordSets(SecurityUtils.currentUserId(), subjectId));
    }

    /** 4.6c 讲义阅读学习记录（按讲义汇总分页） */
    @GetMapping("/resource-reads")
    public Result<PageResult<ResourceReadSummaryVO>> resourceReads(
            @Valid @ModelAttribute PageQuery pageQuery,
            @RequestParam(required = false) Long subjectId) {
        return Result.ok(studyService.resourceReads(
                SecurityUtils.currentUserId(), pageQuery.getPage(), pageQuery.getSize(), subjectId));
    }

    /** 4.7 个人统计 */
    @GetMapping("/stats")
    public Result<StudyStatsVO> stats(@RequestParam(defaultValue = "30") int days) {
        if (days < 1 || days > 366) throw new BusinessException(ErrorCode.PARAM_ERROR, "days 必须在 1 到 366 之间");
        Long userId = SecurityUtils.currentUserId();
        StudyStatsVO snapshot = studyService.stats(userId);
        return Result.ok(days == 30 ? snapshot : snapshot.withDaily(studyService.dailyStats(userId, days)));
    }
}
