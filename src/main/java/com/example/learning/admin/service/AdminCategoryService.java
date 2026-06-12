package com.example.learning.admin.service;

import com.example.learning.admin.dto.CategoryCreateRequest;
import com.example.learning.admin.dto.CategoryUpdateRequest;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.config.CacheConfig;
import com.example.learning.question.entity.Category;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminCategoryService {

    private final CategoryRepository categoryRepository;
    private final QuestionRepository questionRepository;

    public AdminCategoryService(CategoryRepository categoryRepository, QuestionRepository questionRepository) {
        this.categoryRepository = categoryRepository;
        this.questionRepository = questionRepository;
    }

    /** 5.1.8 新增分类 */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public Long create(CategoryCreateRequest request) {
        if (request.parentId() != null) {
            Category parent = categoryRepository.findById(request.parentId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "上级分类不存在"));
            if (parent.getParentId() != null) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "分类最多两级（科目→章节）");
            }
        }
        Category category = new Category();
        category.setName(request.name().trim());
        category.setParentId(request.parentId());
        category.setSort(request.sort() == null ? 0 : request.sort());
        return categoryRepository.save(category).getId();
    }

    /** 5.1.9 修改分类 */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public void update(Long id, CategoryUpdateRequest request) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "分类不存在"));
        if (request.name() != null && !request.name().isBlank()) {
            category.setName(request.name().trim());
        }
        if (request.sort() != null) {
            category.setSort(request.sort());
        }
        categoryRepository.save(category);
    }

    /** 5.1.10 删除分类（有题目或子类 → 40900） */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public void delete(Long id) {
        categoryRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "分类不存在"));
        if (categoryRepository.existsByParentId(id)) {
            throw new BusinessException(ErrorCode.CONFLICT, "该分类下存在子分类，无法删除");
        }
        if (questionRepository.countByCategoryId(id) > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该分类下存在题目，无法删除");
        }
        categoryRepository.deleteById(id);
    }
}
