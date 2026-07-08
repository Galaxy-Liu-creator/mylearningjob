package com.example.learning.question.controller;

import com.example.learning.admin.dto.CategoryCreateRequest;
import com.example.learning.admin.dto.IdVO;
import com.example.learning.admin.service.AdminCategoryService;
import com.example.learning.common.result.Result;
import com.example.learning.question.dto.CategoryVO;
import com.example.learning.question.service.CategoryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 契约 3.1 GET /api/categories（公开）
 * 3.1b POST /api/categories（登录即可）：题库共建——普通用户上传资料时可自建分类。
 * 管理端的增删改仍走 /api/admin/categories（需 ROLE_ADMIN）。
 */
@RestController
public class CategoryController {

    private final CategoryService categoryService;
    private final AdminCategoryService adminCategoryService;

    public CategoryController(CategoryService categoryService, AdminCategoryService adminCategoryService) {
        this.categoryService = categoryService;
        this.adminCategoryService = adminCategoryService;
    }

    @GetMapping("/api/categories")
    public Result<List<CategoryVO>> categories() {
        return Result.ok(categoryService.tree());
    }

    /** 3.1b 新建分类（登录用户，用于上传资料时自定义分类）；复用管理端创建逻辑（含两级校验） */
    @PostMapping("/api/categories")
    public Result<IdVO> create(@Valid @RequestBody CategoryCreateRequest request) {
        return Result.ok(new IdVO(adminCategoryService.create(request)));
    }
}
