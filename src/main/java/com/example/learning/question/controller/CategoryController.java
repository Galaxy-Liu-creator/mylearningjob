package com.example.learning.question.controller;

import com.example.learning.common.result.Result;
import com.example.learning.question.dto.CategoryVO;
import com.example.learning.question.service.CategoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 契约 3.1 GET /api/categories（公开）
 */
@RestController
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping("/api/categories")
    public Result<List<CategoryVO>> categories() {
        return Result.ok(categoryService.tree());
    }
}
