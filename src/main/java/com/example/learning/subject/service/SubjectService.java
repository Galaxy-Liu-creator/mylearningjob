package com.example.learning.subject.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.entity.Category;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.QuestionService;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.subject.dto.CreateSubjectRequest;
import com.example.learning.subject.dto.SubjectVO;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 学科服务
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SubjectService {

    private final SubjectRepository subjectRepository;
    private final QuestionRepository questionRepository;
    private final CategoryRepository categoryRepository;
    private final QuestionService questionService;
    private final LearningResourceRepository resourceRepository;

    /**
     * 创建学科
     */
    @Transactional
    public Subject createSubject(CreateSubjectRequest request) {
        Subject subject = new Subject();
        subject.setName(request.name());
        subject.setDescription(request.description());
        subject.setCoverUrl(request.coverUrl());
        subject.setSort(request.sort() != null ? request.sort() : 0);
        subject.setStatus(1);

        return subjectRepository.save(subject);
    }

    /**
     * 更新学科
     */
    @Transactional
    public Subject updateSubject(Long id, CreateSubjectRequest request) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));

        subject.setName(request.name());
        subject.setDescription(request.description());
        subject.setCoverUrl(request.coverUrl());
        if (request.sort() != null) {
            subject.setSort(request.sort());
        }

        return subjectRepository.save(subject);
    }

    /**
     * 查询所有启用的学科
     */
    public List<SubjectVO> getAllSubjects() {
        List<Subject> subjects = subjectRepository.findByStatusOrderBySort(1);
        return subjects.stream().map(this::toVO).toList();
    }

    /**
     * 查询学科详情
     */
    public SubjectVO getSubjectDetail(Long id) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        return toVO(subject);
    }

    /**
     * 删除学科
     */
    @Transactional
    public void deleteSubject(Long id) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));

        // 检查是否有关联数据
        Set<Long> categoryIds = resolveSubjectCategoryIds(subject);
        long questionCount = categoryIds.isEmpty() ? 0
                : questionRepository.countByStatusAndCategoryIdIn(1, categoryIds);
        long resourceCount = resourceRepository.countBySubjectIdAndStatus(id, ResourceStatus.PUBLISHED);

        if (questionCount > 0 || resourceCount > 0) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "该学科下存在题目或学习资源，无法删除");
        }

        subjectRepository.deleteById(id);
    }

    /**
     * 启用/禁用学科
     */
    @Transactional
    public void toggleStatus(Long id) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));

        subject.setStatus(subject.getStatus() == 1 ? 0 : 1);
        subjectRepository.save(subject);
    }

    private SubjectVO toVO(Subject subject) {
        // 统计题目数和资源数
        // 题目数：学科与题库（category）按名称关联——学科名对应顶级分类，统计其自身 + 子分类下的启用题目。
        // 与导入发布（PublishImportService 按学科名 find-or-create 顶级分类）保持一致。
        Set<Long> categoryIds = resolveSubjectCategoryIds(subject);
        long questionCount = categoryIds.isEmpty() ? 0
                : questionRepository.countByStatusAndCategoryIdIn(1, categoryIds);
        long resourceCount = resourceRepository.countBySubjectIdAndStatus(
                subject.getId(), ResourceStatus.PUBLISHED);

        return new SubjectVO(
                subject.getId(),
                subject.getName(),
                subject.getDescription(),
                subject.getCoverUrl(),
                subject.getSort(),
                subject.getStatus(),
                questionCount,
                resourceCount,
                subject.getCreatedAt(),
                subject.getUpdatedAt()
        );
    }

    /**
     * 学科题库：返回该学科下全部题目的详情（view 模式，含答案/解析），供「学科中心 → 题库」整页展示。
     */
    public List<QuestionDetailVO> getSubjectQuestions(Long subjectId, Long userId) {
        Subject subject = subjectRepository.findById(subjectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        Set<Long> categoryIds = resolveSubjectCategoryIds(subject);
        return questionService.detailsByCategories(userId, categoryIds);
    }

    /** 学科随机练习：解析学科分类集合后随机抽题（practice 模式） */
    public List<QuestionDetailVO> subjectRandom(Long subjectId, Long userId, String typesCsv, int count) {
        Subject subject = subjectRepository.findById(subjectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        Set<Long> categoryIds = resolveSubjectCategoryIds(subject);
        if (categoryIds.isEmpty()) {
            return List.of();
        }
        return questionService.randomByCategories(userId, categoryIds, typesCsv, count);
    }

    /** 学科分类集合（顶级 + 子分类）；空表示该学科尚无题库 */
    public Set<Long> subjectCategoryIds(Long subjectId) {
        Subject subject = subjectRepository.findById(subjectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        return resolveSubjectCategoryIds(subject);
    }

    /**
     * 解析学科归属的分类集合：按学科名匹配顶级分类，返回该顶级分类自身 + 其全部子分类 id。
     * 学科名无对应顶级分类时返回空集合（该学科尚无题库）。
     */
    public Set<Long> resolveSubjectCategoryIds(Subject subject) {
        Set<Long> ids = new LinkedHashSet<>();
        if (subject.getName() == null || subject.getName().isBlank()) {
            return ids;
        }
        categoryRepository.findFirstByNameAndParentIdIsNull(subject.getName()).ifPresent(root -> {
            ids.add(root.getId());
            for (Category child : categoryRepository.findByParentId(root.getId())) {
                ids.add(child.getId());
            }
        });
        return ids;
    }
}
