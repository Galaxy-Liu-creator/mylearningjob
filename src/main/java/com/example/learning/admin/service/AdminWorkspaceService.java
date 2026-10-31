package com.example.learning.admin.service;

import com.example.learning.admin.dto.AdminWorkspaceVO;
import com.example.learning.admin.mapper.AdminWorkspaceMapper;
import com.example.learning.question.dto.CategoryVO;
import com.example.learning.question.service.CategoryService;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class AdminWorkspaceService {
    private final AdminWorkspaceMapper mapper;
    private final SubjectRepository subjects;
    private final CategoryService categories;

    public AdminWorkspaceService(AdminWorkspaceMapper mapper, SubjectRepository subjects, CategoryService categories) {
        this.mapper = mapper;
        this.subjects = subjects;
        this.categories = categories;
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
        Set<Long> assigned = new HashSet<>();
        List<AdminWorkspaceVO.Course> courses = new ArrayList<>();
        for (Subject subject : subjects.findAll().stream()
                .sorted(Comparator.comparing(Subject::getSort).thenComparing(Subject::getId)).toList()) {
            var direct = counts.getOrDefault(subject.getId(), Map.of());
            Set<Long> included = new HashSet<>(direct.keySet());
            for (Long id : List.copyOf(included)) {
                CategoryVO category = byId.get(id);
                if (category == null) throw new IllegalStateException("Course references a missing category: " + id);
                includeDescendants(category, included);
                while (category != null) {
                    assigned.add(category.id());
                    category = byId.get(category.parentId());
                }
            }
            assigned.addAll(included);
            var chapters = byId.values().stream()
                    .filter(c -> included.contains(c.id()) && !included.contains(c.parentId()))
                    .map(c -> courseCategory(c, included, direct)).toList();
            courses.add(new AdminWorkspaceVO.Course(subject.getId(), subject.getName(), subject.getDescription(),
                    subject.getSort(), subject.getStatus(), direct.values().stream().mapToLong(Long::longValue).sum(), chapters));
        }
        return new AdminWorkspaceVO(courses, unassigned(roots, assigned), mapper.pendingImportCount(), mapper.recentImports());
    }

    private void flatten(List<CategoryVO> nodes, Map<Long, CategoryVO> result) {
        for (var node : nodes) { result.put(node.id(), node); flatten(node.children(), result); }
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
        var children = node.children().stream().filter(c -> included.contains(c.id()))
                .map(c -> courseCategory(c, included, direct)).toList();
        long count = direct.getOrDefault(node.id(), 0L) + children.stream().mapToLong(CategoryVO::questionCount).sum();
        return new CategoryVO(node.id(), node.name(), node.parentId(), node.sort(), count, children);
    }
    private List<CategoryVO> unassigned(List<CategoryVO> nodes, Set<Long> assigned) {
        List<CategoryVO> result = new ArrayList<>();
        for (var node : nodes) {
            var children = unassigned(node.children(), assigned);
            if (assigned.contains(node.id())) result.addAll(children);
            else result.add(new CategoryVO(node.id(), node.name(), node.parentId(), node.sort(),
                    node.questionCount() - node.children().stream().mapToLong(CategoryVO::questionCount).sum()
                            + children.stream().mapToLong(CategoryVO::questionCount).sum(), children));
        }
        return result;
    }
}
