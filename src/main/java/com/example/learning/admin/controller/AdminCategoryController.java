package com.example.learning.admin.controller;

import com.example.learning.admin.dto.CategoryCreateRequest;
import com.example.learning.admin.dto.CategoryUpdateRequest;
import com.example.learning.admin.dto.IdVO;
import com.example.learning.admin.service.AdminCategoryService;
import com.example.learning.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 契约 5.1.8~5.1.10 分类管理 /api/admin/categories（需 ROLE_ADMIN）
 */
@RestController
@RequestMapping("/api/admin/categories")
public class AdminCategoryController {

    private final AdminCategoryService adminCategoryService;

    public AdminCategoryController(AdminCategoryService adminCategoryService) {
        this.adminCategoryService = adminCategoryService;
    }

    /** 5.1.8 新增分类 */
    @PostMapping
    public Result<IdVO> create(@Valid @RequestBody CategoryCreateRequest request) {
        return Result.ok(new IdVO(adminCategoryService.create(request)));
    }

    /** 5.1.9 修改分类 */
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody CategoryUpdateRequest request) {
        adminCategoryService.update(id, request);
        return Result.ok();
    }

    /** 5.1.10 删除分类 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        adminCategoryService.delete(id);
        return Result.ok();
    }
}
