package com.example.learning.subject.controller;

import com.example.learning.common.result.Result;
import com.example.learning.subject.dto.CreateSubjectRequest;
import com.example.learning.subject.dto.SubjectVO;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.service.SubjectService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
     * 更新学科
     */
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
     * 删除学科
     */
    @DeleteMapping("/{id}")
    public Result<Void> deleteSubject(@PathVariable Long id) {
        subjectService.deleteSubject(id);
        return Result.ok(null);
    }

    /**
     * 启用/禁用学科
     */
    @PutMapping("/{id}/toggle-status")
    public Result<Void> toggleStatus(@PathVariable Long id) {
        subjectService.toggleStatus(id);
        return Result.ok(null);
    }
}
