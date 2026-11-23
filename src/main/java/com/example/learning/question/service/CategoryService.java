package com.example.learning.question.service;

import com.example.learning.config.CacheConfig;
import com.example.learning.question.dto.CategoryVO;
import com.example.learning.question.entity.Category;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 分类树：一次查全表在内存组树（两级），结果缓存。
 */
@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final QuestionRepository questionRepository;

    public CategoryService(CategoryRepository categoryRepository, QuestionRepository questionRepository) {
        this.categoryRepository = categoryRepository;
        this.questionRepository = questionRepository;
    }

    @Cacheable(cacheNames = CacheConfig.CACHE_CATEGORIES, sync = true)
    public List<CategoryVO> tree() {
        List<Category> all = categoryRepository.findAllByOrderBySortAscIdAsc();

        Map<Long, Long> directCounts = new HashMap<>();
        for (Object[] row : questionRepository.countGroupByCategory()) {
            directCounts.put((Long) row[0], (Long) row[1]);
        }

        Map<Long, List<Category>> byParent = new HashMap<>();
        for (Category category : all) {
            byParent.computeIfAbsent(category.getParentId(), k -> new ArrayList<>()).add(category);
        }

        List<CategoryVO> roots = new ArrayList<>();
        for (Category top : byParent.getOrDefault(null, List.of())) {
            List<CategoryVO> children = new ArrayList<>();
            long total = directCounts.getOrDefault(top.getId(), 0L);
            for (Category child : byParent.getOrDefault(top.getId(), List.of())) {
                long childCount = directCounts.getOrDefault(child.getId(), 0L);
                total += childCount;
                children.add(new CategoryVO(child.getId(), child.getName(), child.getParentId(),
                        child.getSort(), childCount, new ArrayList<>()));
            }
            roots.add(new CategoryVO(top.getId(), top.getName(), top.getParentId(),
                    top.getSort(), total, children));
        }
        return roots;
    }

    /** Retain only this subject's categories and the ancestors needed to render the tree. */
    public List<CategoryVO> filteredTree(java.util.Set<Long> ids) {
        List<CategoryVO> result = new ArrayList<>();
        for (CategoryVO root : tree()) {
            var children = root.children().stream().filter(child -> ids.contains(child.id())).toList();
            if (!ids.contains(root.id()) && children.isEmpty()) continue;
            long direct = ids.contains(root.id()) ? root.questionCount() - root.children().stream().mapToLong(CategoryVO::questionCount).sum() : 0;
            result.add(new CategoryVO(root.id(), root.name(), root.parentId(), root.sort(),
                    direct + children.stream().mapToLong(CategoryVO::questionCount).sum(), children));
        }
        return result;
    }
}
