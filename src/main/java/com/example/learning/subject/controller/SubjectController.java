package com.example.learning.subject.controller;

import com.example.learning.common.result.Result;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.security.SecurityUtils;
import com.example.learning.subject.dto.CreateSubjectRequest;
import com.example.learning.subject.dto.SubjectVO;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.service.SubjectService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 学科Controller
 */
@RestController
@RequestMapping("/api/subjects")
@RequiredArgsConstructor
public class SubjectController {

    private final SubjectService subjectService;

    /**
     * 创建学科
     */
    @PostMapping
    public Result<Subject> createSubject(@Valid @RequestBody CreateSubjectRequest request) {
        Subject subject = subjectService.createSubject(request);
        return Result.ok(subject);
    }

    /**
     * 更新学科（仅管理员）
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    public Result<Subject> updateSubject(@PathVariable Long id,
                                          @Valid @RequestBody CreateSubjectRequest request) {
        Subject subject = subjectService.updateSubject(id, request);
        return Result.ok(subject);
    }

    /**
     * 查询所有学科
     */
    @GetMapping
    public Result<List<SubjectVO>> getAllSubjects() {
        List<SubjectVO> subjects = subjectService.getAllSubjects();
        return Result.ok(subjects);
    }

    /**
     * 查询学科详情
     */
    @GetMapping("/{id}")
    public Result<SubjectVO> getSubjectDetail(@PathVariable Long id) {
        SubjectVO subject = subjectService.getSubjectDetail(id);
        return Result.ok(subject);
    }

    /**
     * 查询学科题库：返回该学科下全部题目（含答案/解析），供「学科中心 → 题库」整页展示。
     */
    @GetMapping("/{id}/questions")
    public Result<List<QuestionDetailVO>> getSubjectQuestions(@PathVariable Long id) {
        return Result.ok(subjectService.getSubjectQuestions(id, SecurityUtils.currentUserId()));
    }

    /**
     * 学科随机练习：本学科随机抽题（practice 模式，不含答案）。
     */
    @GetMapping("/{id}/random")
    public Result<List<QuestionDetailVO>> subjectRandom(
            @PathVariable Long id,
            @RequestParam(required = false) String types,
            @RequestParam(required = false, defaultValue = "10") Integer count) {
        return Result.ok(subjectService.subjectRandom(id, SecurityUtils.currentUserId(), types, count));
    }

    /**
     * 删除学科（仅管理员）
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteSubject(@PathVariable Long id) {
        subjectService.deleteSubject(id);
        return Result.ok(null);
    }

    /**
     * 启用/禁用学科（仅管理员）
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}/toggle-status")
    public Result<Void> toggleStatus(@PathVariable Long id) {
        subjectService.toggleStatus(id);
        return Result.ok(null);
    }
}
