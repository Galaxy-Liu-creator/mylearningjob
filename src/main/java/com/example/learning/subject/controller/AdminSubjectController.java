package com.example.learning.subject.controller;

import com.example.learning.common.result.Result;
import com.example.learning.security.SecurityUtils;
import com.example.learning.subject.dto.SubjectCoverRequest;
import com.example.learning.subject.dto.SubjectVO;
import com.example.learning.subject.service.SubjectService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理员专用的学科封面控制器。 */
@RestController
@RequestMapping("/api/admin/subjects")
@RequiredArgsConstructor
public class AdminSubjectController {

    private final SubjectService subjectService;

    @PreAuthorize("hasRole('ADMIN')")
    @org.springframework.web.bind.annotation.PostMapping
    public Result<SubjectVO> create(@Valid @RequestBody com.example.learning.subject.dto.CreateSubjectRequest request) {
        return Result.ok(subjectService.createSubject(request));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}/cover")
    public Result<SubjectVO> updateCover(@PathVariable Long id,
                                         @Valid @RequestBody SubjectCoverRequest request) {
        return Result.ok(subjectService.updateCover(id, request.storedFileId(), request.reason(), SecurityUtils.currentUser()));
    }
}
