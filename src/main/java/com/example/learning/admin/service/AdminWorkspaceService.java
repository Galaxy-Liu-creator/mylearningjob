package com.example.learning.admin.service;

import com.example.learning.admin.dto.AdminWorkspaceVO;
import com.example.learning.admin.mapper.AdminWorkspaceMapper;
import com.example.learning.question.dto.CategoryVO;
import com.example.learning.question.entity.Category;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.service.CategoryService;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class AdminWorkspaceService {
    private final AdminWorkspaceMapper mapper;
    private final SubjectRepository subjects;
    private final CategoryService categories;
    private final CategoryRepository categoryRepository;

    public AdminWorkspaceService(AdminWorkspaceMapper mapper, SubjectRepository subjects, CategoryService categories,
                                 CategoryRepository categoryRepository) {
        this.mapper = mapper;
        this.subjects = subjects;
        this.categories = categories;
        this.categoryRepository = categoryRepository;
    }

    @Transactional(readOnly = true)
    public AdminWorkspaceVO snapshot() {
        var roots = categories.tree();
        Map<Long, CategoryVO> byId = new LinkedHashMap<>();
        flatten(roots, byId);

        Map<Long, Map<Long, Long>> counts = new HashMap<>();
        for (var row : mapper.courseCategoryCounts()) {
            counts.computeIfAbsent(row.subjectId(), ignored -> new HashMap<>()).put(row.categoryId(), row.questionCount());
        }

        Map<Long, List<AdminWorkspaceVO.CourseResource>> resourcesBySubject = new HashMap<>();
        for (var item : Optional.ofNullable(mapper.publishedResources()).orElse(List.of())) {
            resourcesBySubject.computeIfAbsent(item.subjectId(), ignored -> new ArrayList<>()).add(item);
        }

        Map<Long, List<AdminWorkspaceVO.CourseQuestionSet>> setsBySubject = new HashMap<>();
        for (var item : Optional.ofNullable(mapper.publishedQuestionSets()).orElse(List.of())) {
            setsBySubject.computeIfAbsent(item.subjectId(), ignored -> new ArrayList<>()).add(item);
        }

        Set<Long> assigned = new HashSet<>();
        List<AdminWorkspaceVO.Course> courses = new ArrayList<>();
        var scoped = categoryRepository.findAllByOrderBySortAscIdAsc().stream()
                .filter(category -> category.getSubjectId() != null)
                .collect(Collectors.groupingBy(Category::getSubjectId));

        for (Subject subject : subjects.findAll().stream()
                .sorted(Comparator.comparing(Subject::getSort).thenComparing(Subject::getId)).toList()) {
            var direct = counts.getOrDefault(subject.getId(), Map.of());
            var courseResources = resourcesBySubject.getOrDefault(subject.getId(), List.of());
            var courseSets = setsBySubject.getOrDefault(subject.getId(), List.of());
            var scopedCategories = scoped.getOrDefault(subject.getId(), List.of());

            Long rootCategoryId = scopedCategories.stream()
                    .filter(category -> category.getParentId() == null)
                    .map(Category::getId)
                    .findFirst()
                    .orElse(null);

            Set<Long> included = new HashSet<>(direct.keySet());
            for (var category : scopedCategories) {
                assigned.add(category.getId());
                if (category.getParentId() != null) {
                    included.add(category.getId());
                }
            }
            for (var res : courseResources) {
                if (res.categoryId() != null && !res.categoryId().equals(rootCategoryId)) {
                    included.add(res.categoryId());
                }
            }
            for (var set : courseSets) {
                if (set.categoryId() != null && !set.categoryId().equals(rootCategoryId)) {
                    included.add(set.categoryId());
                }
            }
            if (rootCategoryId != null) {
                included.remove(rootCategoryId);
                assigned.add(rootCategoryId);
            }

            for (Long id : List.copyOf(included)) {
                CategoryVO category = byId.get(id);
                if (category == null) {
                    throw new IllegalStateException("Course references a missing category: " + id);
                }
                includeDescendants(category, included);
                while (category != null) {
                    assigned.add(category.id());
                    category = byId.get(category.parentId());
                }
            }
            assigned.addAll(included);

            var chapters = byId.values().stream()
                    .filter(c -> included.contains(c.id()) && !included.contains(c.parentId()))
                    .map(c -> courseCategory(c, included, direct))
                    .toList();

            long totalQuestions = direct.values().stream().mapToLong(Long::longValue).sum();
            courses.add(new AdminWorkspaceVO.Course(
                    subject.getId(),
                    subject.getName(),
                    subject.getDescription(),
                    subject.getSort(),
                    subject.getStatus(),
                    totalQuestions,
                    chapters,
                    rootCategoryId,
                    courseResources.size(),
                    courseSets.size(),
                    courseResources,
                    courseSets
            ));
        }
        return new AdminWorkspaceVO(courses, unassigned(roots, assigned), mapper.pendingImportCount(), mapper.recentImports());
    }

    private void flatten(List<CategoryVO> nodes, Map<Long, CategoryVO> result) {
        for (var node : nodes) {
            result.put(node.id(), node);
            flatten(node.children(), result);
        }
    }

    private void includeDescendants(CategoryVO node, Set<Long> included) {
        for (var child : node.children()) {
            if (child.questionCount() == 0 || included.contains(child.id())) {
                included.add(child.id());
                includeDescendants(child, included);
            }
        }
    }

    private CategoryVO courseCategory(CategoryVO node, Set<Long> included, Map<Long, Long> direct) {
        var children = node.children().stream()
                .filter(c -> included.contains(c.id()))
                .map(c -> courseCategory(c, included, direct))
                .toList();
        long count = direct.getOrDefault(node.id(), 0L) + children.stream().mapToLong(CategoryVO::questionCount).sum();
        return new CategoryVO(node.id(), node.name(), node.parentId(), node.sort(), count, children);
    }

    private List<CategoryVO> unassigned(List<CategoryVO> nodes, Set<Long> assigned) {
        List<CategoryVO> result = new ArrayList<>();
        for (var node : nodes) {
            var children = unassigned(node.children(), assigned);
            if (assigned.contains(node.id())) {
                result.addAll(children);
            } else {
                result.add(new CategoryVO(
                        node.id(),
                        node.name(),
                        node.parentId(),
                        node.sort(),
                        node.questionCount() - node.children().stream().mapToLong(CategoryVO::questionCount).sum()
                                + children.stream().mapToLong(CategoryVO::questionCount).sum(),
                        children
                ));
            }
        }
        return result;
    }
}
