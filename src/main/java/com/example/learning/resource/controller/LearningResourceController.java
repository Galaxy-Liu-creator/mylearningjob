package com.example.learning.resource.controller;

import com.example.learning.common.result.Result;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.dto.UpdateResourceRequest;
import com.example.learning.resource.service.LearningResourceService;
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

    /**
     * 查询资源详情
     */
    @GetMapping("/{id}")
    public Result<ResourceVO> getResourceDetail(@PathVariable Long id) {
        ResourceVO resource = resourceService.getResourceDetail(id);
        return Result.ok(resource);
    }

    /**
     * 根据学科查询资源列表
     */
    @GetMapping
    public Result<List<ResourceVO>> getResources(@RequestParam(required = false) Long subjectId,
                                                   @RequestParam(required = false) Long categoryId) {
        List<ResourceVO> resources;
        if (subjectId != null) {
            resources = resourceService.getResourcesBySubject(subjectId);
        } else if (categoryId != null) {
            resources = resourceService.getResourcesByCategory(categoryId);
        } else {
            throw new IllegalArgumentException("必须提供subjectId或categoryId");
        }
        return Result.ok(resources);
    }

    /**
     * 编辑资源基本信息（标题/摘要）
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    public Result<ResourceVO> updateResource(@PathVariable Long id,
                                             @Valid @RequestBody UpdateResourceRequest request) {
        return Result.ok(resourceService.updateResource(id, request.title(), request.summary()));
    }

    /**
     * 删除资源（仅管理员）
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteResource(@PathVariable Long id) {
        resourceService.deleteResource(id);
        return Result.ok(null);
    }
}
