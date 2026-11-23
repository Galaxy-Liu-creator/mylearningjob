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
 * POST /api/categories（管理员）：正式分类创建；普通用户通过上传请求提交待审核名称。
 * 管理端的增删改仍走 /api/admin/categories（需 ROLE_ADMIN）。
 */
@RestController
public class CategoryController {

    private final CategoryService categoryService;
    private final AdminCategoryService adminCategoryService;
    private final com.example.learning.subject.service.SubjectService subjectService;

    public CategoryController(CategoryService categoryService, AdminCategoryService adminCategoryService,
                              com.example.learning.subject.service.SubjectService subjectService) {
        this.categoryService = categoryService;
        this.adminCategoryService = adminCategoryService;
        this.subjectService = subjectService;
    }

    @GetMapping("/api/categories")
    public Result<List<CategoryVO>> categories(@org.springframework.web.bind.annotation.RequestParam(required = false) Long subjectId) {
        return Result.ok(subjectId == null ? categoryService.tree() : categoryService.filteredTree(subjectService.uploadCategoryIds(subjectId)));
    }

    /** 正式分类仅管理员创建；顶级分类同时建立学科。 */
    @PostMapping("/api/categories")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public Result<IdVO> create(@Valid @RequestBody CategoryCreateRequest request) {
        return Result.ok(new IdVO(adminCategoryService.create(request)));
    }
}
