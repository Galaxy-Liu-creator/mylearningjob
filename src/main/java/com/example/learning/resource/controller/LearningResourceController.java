package com.example.learning.resource.controller;

import com.example.learning.common.result.Result;
import com.example.learning.resource.dto.RecordResourceReadRequest;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.dto.UpdateResourceRequest;
import com.example.learning.resource.service.LearningResourceService;
import com.example.learning.resource.service.ResourceReadingService;
import com.example.learning.security.AuthUser;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 学习资源Controller
 */
@RestController
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class LearningResourceController {

    private final LearningResourceService resourceService;
    private final ResourceReadingService resourceReadingService;

    /**
     * 查询资源详情
     */
    @GetMapping("/{id}")
    public Result<ResourceVO> getResourceDetail(@PathVariable Long id) {
        AuthUser actor = SecurityUtils.currentUser();
        ResourceVO resource = resourceService.getResourceDetail(id, actor);
        return Result.ok(resource);
    }

    /**
     * 根据学科查询资源列表
     */
    @GetMapping
    public Result<List<ResourceVO>> getResources(@RequestParam(required = false) Long subjectId,
                                                   @RequestParam(required = false) Long categoryId) {
        AuthUser actor = SecurityUtils.currentUser();
        List<ResourceVO> resources;
        if (subjectId != null) {
            resources = resourceService.getResourcesBySubject(subjectId, actor);
        } else if (categoryId != null) {
            resources = resourceService.getResourcesByCategory(categoryId, actor);
        } else {
            throw new IllegalArgumentException("必须提供subjectId或categoryId");
        }
        return Result.ok(resources);
    }

    /**
     * 上报讲义阅读进度与有效时长（纳入学习总览、学习日历与连续学习统计）
     */
    @PostMapping("/{id}/read-progress")
    public Result<Void> recordReadProgress(@PathVariable Long id,
                                           @Valid @RequestBody(required = false) RecordResourceReadRequest request) {
        resourceReadingService.recordReading(id, request, SecurityUtils.currentUser());
        return Result.ok(null);
    }

    /**
     * 编辑资源基本信息（标题/摘要）
     */
    @PutMapping("/{id}")
    public Result<ResourceVO> updateResource(@PathVariable Long id,
                                             @Valid @RequestBody UpdateResourceRequest request) {
        AuthUser actor = SecurityUtils.currentUser();
        return Result.ok(resourceService.updateResource(id, request.title(), request.summary(), actor));
    }

    /**
     * 删除资源（仅管理员）
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteResource(@PathVariable Long id) {
        resourceService.deleteResource(id, SecurityUtils.currentUser());
        return Result.ok(null);
    }
}
