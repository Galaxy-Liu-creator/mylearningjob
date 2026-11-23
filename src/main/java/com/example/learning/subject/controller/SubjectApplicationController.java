package com.example.learning.subject.controller;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.*;
import com.example.learning.security.SecurityUtils;
import com.example.learning.subject.entity.SubjectApplication;
import com.example.learning.subject.repository.SubjectApplicationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor @RequestMapping("/api/subject-applications")
public class SubjectApplicationController {
    private final SubjectApplicationRepository applications;

    @GetMapping("/{id}")
    public Result<SubjectApplication> detail(@PathVariable Long id) {
        var actor = SecurityUtils.currentUser();
        var application = "ROLE_ADMIN".equals(actor.role()) ? applications.findById(id)
                : applications.findByIdAndOwnerUserId(id, actor.id());
        return Result.ok(application.orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)));
    }
}
