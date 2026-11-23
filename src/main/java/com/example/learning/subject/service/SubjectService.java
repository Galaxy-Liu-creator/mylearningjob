package com.example.learning.subject.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.entity.Category;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.QuestionService;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.subject.dto.CreateSubjectRequest;
import com.example.learning.subject.dto.SubjectVO;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import com.example.learning.security.AuthUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 学科服务
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SubjectService {

    private static final Pattern PUBLIC_FILE_ROUTE = Pattern.compile("^/api/public/files/([1-9]\\d*)$");

    private final SubjectRepository subjectRepository;
    private final QuestionRepository questionRepository;
    private final CategoryRepository categoryRepository;
    private final QuestionService questionService;
    private final LearningResourceRepository resourceRepository;
    private final StoredFileService storedFileService;
    private final SubjectCatalogService catalog;

    /**
     * 创建学科
     */
    @Transactional
    public SubjectVO createSubject(CreateSubjectRequest request) {
        return toVO(catalog.create(request, com.example.learning.security.SecurityUtils.currentUser()));
    }

    /**
     * 更新学科
     */
    @Transactional
    public SubjectVO updateSubject(Long id, CreateSubjectRequest request) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));

        SubjectCatalogService.requireAdmin(com.example.learning.security.SecurityUtils.currentUser());
        catalog.rename(subject, request.name(), com.example.learning.security.SecurityUtils.currentUser());
        subject.setDescription(request.description());
        if (request.sort() != null) {
            subject.setSort(request.sort());
        }

        return toVO(subjectRepository.save(subject));
    }

    /**
     * 将经过扫描的图片作为学科公开封面，或撤销当前封面。
     * cover_url 只保存由服务端生成的公开文件路由，永不信任客户端 URL。
     */
    @Transactional
    public SubjectVO updateCover(Long subjectId, Long storedFileId, String reason, AuthUser actor) {
        Subject subject = subjectRepository.findById(subjectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        String oldCoverUrl = publicCoverUrl(subject.getCoverUrl());

        if (storedFileId == null) {
            if (oldCoverUrl == null) {
                subject.setCoverUrl(null);
                return toVO(subjectRepository.save(subject));
            }
            revokeExclusiveCover(subjectId, oldCoverUrl, reason, actor);
            subject.setCoverUrl(null);
            return toVO(subjectRepository.save(subject));
        }

        StoredFile nextFile = storedFileService.requireSafe(
                storedFileId, actor.id(), StoredFile.Purpose.IMAGE, true);
        String nextCoverUrl = publicFileUrl(nextFile.getId());
        if (nextCoverUrl.equals(oldCoverUrl)) {
            return toVO(subject);
        }
        if (nextFile.getVisibility() == StoredFile.Visibility.PUBLISHED_PUBLIC) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION,
                    "该图片已被其他公开业务关联，不能直接作为学科封面");
        }

        storedFileService.updatePublication(nextFile.getId(), true, "SUBJECT_COVER", subjectId, reason, actor);
        subject.setCoverUrl(nextCoverUrl);
        subject = subjectRepository.save(subject);
        if (oldCoverUrl != null) {
            revokeExclusiveCover(subjectId, oldCoverUrl, reason, actor);
        }
        return toVO(subject);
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

        if (questionCount > 0 || questionRepository.countPublishedBySubjectId(id) > 0 || resourceCount > 0) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "该学科下存在题目或学习资源，无法删除");
        }
        if (publicCoverUrl(subject.getCoverUrl()) != null) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "请先撤销学科封面后再删除学科");
        }

        catalog.removeEmptyStructure(id);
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
        // 与学科套题列表一致：已发布题库任务 → 稳定来源文件 ID → 启用题目。
        long questionCount = questionRepository.countPublishedBySubjectId(subject.getId());
        long resourceCount = resourceRepository.countBySubjectIdAndStatus(
                subject.getId(), ResourceStatus.PUBLISHED);

        return new SubjectVO(
                subject.getId(),
                subject.getName(),
                subject.getDescription(),
                publicCoverUrl(subject.getCoverUrl()),
                subject.getSort(),
                subject.getStatus(),
                questionCount,
                questionRepository.countPublishedSetsBySubjectId(subject.getId()),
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

    /** Upload choices may also include categories proven by stable published-task ownership. */
    public Set<Long> uploadCategoryIds(Long subjectId) {
        Set<Long> ids = subjectCategoryIds(subjectId);
        ids.addAll(questionRepository.findPublishedCategoryIdsBySubjectId(subjectId));
        return ids;
    }

    /**
     * 新学科分类按 ID 归属；历史根分类继续使用兼容读取，保留原有章节。
     */
    public Set<Long> resolveSubjectCategoryIds(Subject subject) {
        Set<Long> ids = new LinkedHashSet<>();
        var linked = categoryRepository.findBySubjectId(subject.getId());
        linked.forEach(category -> ids.add(category.getId()));
        var boundRoots = linked.stream().filter(category -> category.getParentId() == null).toList();
        if (!boundRoots.isEmpty()) {
            for (Category root : boundRoots) {
                for (Category child : categoryRepository.findByParentId(root.getId())) {
                    if (child.getSubjectId() == null || subject.getId().equals(child.getSubjectId())) {
                        ids.add(child.getId());
                    }
                }
            }
            return ids;
        }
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

    private void revokeExclusiveCover(Long subjectId, String coverUrl, String reason, AuthUser actor) {
        if (subjectRepository.existsByCoverUrlAndIdNot(coverUrl, subjectId)) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION,
                    "当前封面仍被其他学科关联，不能撤销公开状态");
        }
        Long oldFileId = publicFileId(coverUrl);
        if (!storedFileService.isCurrentPublicationForReference(oldFileId, "SUBJECT_COVER", subjectId)) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION,
                    "当前封面的公开关联无法确认，不能撤销；请先由管理员核验文件审计记录");
        }
        StoredFile oldFile = storedFileService.requireSafe(
                oldFileId, actor.id(), StoredFile.Purpose.IMAGE, true);
        if (oldFile.getVisibility() == StoredFile.Visibility.PUBLISHED_PUBLIC) {
            storedFileService.updatePublication(oldFileId, false, "SUBJECT_COVER", subjectId, reason, actor);
        }
    }

    private String publicCoverUrl(String value) {
        return value != null && PUBLIC_FILE_ROUTE.matcher(value).matches() ? value : null;
    }

    private Long publicFileId(String url) {
        Matcher matcher = PUBLIC_FILE_ROUTE.matcher(url);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("受控公开文件地址格式错误");
        }
        return Long.valueOf(matcher.group(1));
    }

    private String publicFileUrl(Long fileId) {
        return "/api/public/files/" + fileId;
    }
}
