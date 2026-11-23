package com.example.learning.subject.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.config.CacheConfig;
import com.example.learning.question.entity.Category;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.security.AuthUser;
import com.example.learning.subject.dto.CreateSubjectRequest;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.entity.SubjectApplication;
import com.example.learning.subject.repository.SubjectApplicationRepository;
import com.example.learning.subject.repository.SubjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.Locale;

/** One database name claim serializes all subject creation paths, including approval. */
@Service @RequiredArgsConstructor
public class SubjectCatalogService {
    private final SubjectRepository subjects;
    private final CategoryRepository categories;
    private final SubjectApplicationRepository applications;
    private final JdbcTemplate jdbc;

    public static void requireAdmin(AuthUser actor) {
        if (actor == null || !"ROLE_ADMIN".equals(actor.role())) throw new BusinessException(ErrorCode.FORBIDDEN);
    }

    public static String name(String value) {
        if (value == null || value.strip().isEmpty() || value.strip().length() > 50)
            throw new BusinessException(ErrorCode.PARAM_ERROR, "名称须为 1–50 个字符");
        return value.strip();
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public Subject create(CreateSubjectRequest request, AuthUser actor) {
        requireAdmin(actor);
        String displayName = name(request.name());
        String key = displayName.toLowerCase(Locale.ROOT);
        // INSERT ... ON DUPLICATE KEY takes a row lock even when no subject exists yet.
        jdbc.update("INSERT INTO subject_name_claim(normalized_name) VALUES (?) ON DUPLICATE KEY UPDATE normalized_name=VALUES(normalized_name)", key);
        Long claimedId = jdbc.queryForObject("SELECT subject_id FROM subject_name_claim WHERE normalized_name=? FOR UPDATE", Long.class, key);
        if (claimedId != null) return enabled(claimedId);
        var matches = subjects.findByNormalizedName(key);
        if (matches.size() > 1) throw new BusinessException(ErrorCode.CONFLICT, "存在同名历史学科，请先由管理员整理");
        if (!matches.isEmpty()) {
            Subject existing = matches.getFirst();
            requireEnabled(existing);
            jdbc.update("UPDATE subject_name_claim SET subject_id=? WHERE normalized_name=?", existing.getId(), key);
            return existing;
        }
        Subject subject = new Subject();
        subject.setName(displayName); subject.setDescription(request.description());
        subject.setSort(request.sort() == null ? 0 : request.sort()); subject.setStatus(1);
        subject = subjects.saveAndFlush(subject);
        jdbc.update("UPDATE subject_name_claim SET subject_id=? WHERE normalized_name=?", subject.getId(), key);
        root(subject.getId(), false);
        audit("SUBJECT", subject.getId(), actor.id(), "CREATE", null, displayName);
        return subject;
    }

    @Transactional
    public Subject enabled(Long id) {
        Subject subject = subjects.findByIdForUpdate(id).orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        requireEnabled(subject); return subject;
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public void rename(Subject subject, String value, AuthUser actor) {
        requireAdmin(actor);
        String next = name(value), key = next.toLowerCase(Locale.ROOT), before = subject.getName();
        jdbc.update("INSERT INTO subject_name_claim(normalized_name) VALUES (?) ON DUPLICATE KEY UPDATE normalized_name=VALUES(normalized_name)", key);
        Long claimedId = jdbc.queryForObject("SELECT subject_id FROM subject_name_claim WHERE normalized_name=? FOR UPDATE", Long.class, key);
        if (claimedId != null && !claimedId.equals(subject.getId()))
            throw new BusinessException(ErrorCode.CONFLICT, "学科名称已存在");
        if (subjects.findByNormalizedName(key).stream().anyMatch(item -> !item.getId().equals(subject.getId())))
            throw new BusinessException(ErrorCode.CONFLICT, "学科名称已存在");
        jdbc.update("UPDATE subject_name_claim SET subject_id=? WHERE normalized_name=?", subject.getId(), key);
        jdbc.update("DELETE FROM subject_name_claim WHERE subject_id=? AND normalized_name<>?", subject.getId(), key);
        subject.setName(next);
        var boundRoot = categories.findRootForUpdate(subject.getId());
        if (boundRoot.isPresent()) {
            Category root = boundRoot.get();
            root.setName(next);
            categories.save(root);
        } else if (before != null && !before.isBlank()
                && subjects.findByNormalizedName(before.strip().toLowerCase(Locale.ROOT)).size() <= 1) {
            // 历史学科尚无 subject_id 根分类时，仅当旧名称唯一对应单个未绑定根分类才顺带改名并绑定 ID，
            // 防止改名后题库与 RAG 按名称脱节，同时避免同名历史分类误绑定。
            var legacyRoots = categories.findLegacyRootsForUpdate(before);
            if (legacyRoots.size() == 1) {
                Category legacyRoot = legacyRoots.getFirst();
                legacyRoot.setName(next);
                legacyRoot.setSubjectId(subject.getId());
                categories.save(legacyRoot);
                var children = categories.findByParentId(legacyRoot.getId());
                java.util.Set<String> seenNames = new java.util.HashSet<>();
                boolean hasDuplicateChildName = children.stream()
                        .anyMatch(child -> child.getName() != null
                                && !seenNames.add(child.getName().strip().toLowerCase(Locale.ROOT)));
                if (!hasDuplicateChildName) {
                    for (Category child : children) {
                        if (child.getSubjectId() == null) {
                            child.setSubjectId(subject.getId());
                            categories.save(child);
                        }
                    }
                }
            }
        }
        audit("SUBJECT", subject.getId(), actor.id(), "RENAME", before, next);
    }

    private void requireEnabled(Subject subject) {
        if (!Integer.valueOf(1).equals(subject.getStatus()))
            throw new BusinessException(ErrorCode.CONFLICT, "该学科已禁用，请由管理员处理");
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public Category root(Long subjectId) {
        return root(subjectId, true);
    }

    private Category root(Long subjectId, boolean allowLegacy) {
        // Subject row is the durable lock for creating its unique root category.
        jdbc.queryForObject("SELECT id FROM subject WHERE id=? FOR UPDATE", Long.class, subjectId);
        return categories.findRootForUpdate(subjectId).orElseGet(() -> {
            Subject subject = enabled(subjectId);
            if (allowLegacy) {
                var legacy = categories.findLegacyRootsForUpdate(subject.getName());
                if (legacy.size() > 1) throw new BusinessException(ErrorCode.CONFLICT, "存在同名历史分类，请先由管理员整理");
                if (!legacy.isEmpty()) return legacy.getFirst();
            }
            Category root = new Category(); root.setName(name(subject.getName()));
            root.setSubjectId(subjectId); root.setSort(0);
            return categories.saveAndFlush(root);
        });
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public Long category(Long subjectId, String categoryName) {
        Category root = root(subjectId);
        categories.findByIdForUpdate(root.getId()).orElseThrow();
        String displayName = name(categoryName);
        return categories.findChildForUpdate(displayName, root.getId()).orElseGet(() -> {
            Category child = new Category(); child.setName(displayName); child.setSubjectId(subjectId);
            child.setParentId(root.getId()); child.setSort(0); return categories.saveAndFlush(child);
        }).getId();
    }

    @Transactional
    public SubjectApplication apply(String requestedName, Long owner) {
        SubjectApplication application = new SubjectApplication();
        application.setName(name(requestedName)); application.setOwnerUserId(owner);
        application.setStatus(SubjectApplication.Status.PENDING);
        application = applications.saveAndFlush(application);
        audit("APPLICATION", application.getId(), owner, "SUBMIT", null, application.getName());
        return application;
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public Long approve(Long applicationId, Long existingSubjectId, AuthUser actor) {
        requireAdmin(actor);
        SubjectApplication application = locked(applicationId);
        if (application.getStatus() == SubjectApplication.Status.APPROVED) {
            if (existingSubjectId != null && !existingSubjectId.equals(application.getSubjectId()))
                throw new BusinessException(ErrorCode.CONFLICT, "申请已归入另一学科");
            return application.getSubjectId();
        }
        if (application.getStatus() != SubjectApplication.Status.PENDING)
            throw new BusinessException(ErrorCode.CONFLICT, "学科申请已驳回，请重新提交");
        Subject subject = existingSubjectId == null
                ? create(new CreateSubjectRequest(application.getName(), null, null), actor) : enabled(existingSubjectId);
        application.setSubjectId(subject.getId()); application.setStatus(SubjectApplication.Status.APPROVED);
        application.setReviewerUserId(actor.id()); application.setReviewedAt(LocalDateTime.now()); application.setReason(null);
        applications.save(application);
        audit("APPLICATION", applicationId, actor.id(), "APPROVE", "PENDING", "subjectId=" + subject.getId());
        return subject.getId();
    }

    @Transactional
    public void reject(Long applicationId, String reason, AuthUser actor) {
        requireAdmin(actor);
        SubjectApplication application = locked(applicationId);
        if (application.getStatus() != SubjectApplication.Status.PENDING)
            throw new BusinessException(ErrorCode.CONFLICT, "学科申请状态已变化");
        application.setStatus(SubjectApplication.Status.REJECTED); application.setReason(reason);
        application.setReviewerUserId(actor.id()); application.setReviewedAt(LocalDateTime.now());
        applications.save(application);
        audit("APPLICATION", applicationId, actor.id(), "REJECT", "PENDING", reason);
    }

    private SubjectApplication locked(Long id) {
        jdbc.queryForObject("SELECT id FROM subject_application WHERE id=? FOR UPDATE", Long.class, id);
        return applications.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    public void audit(String type, Long id, Long actor, String action, String before, String after) {
        jdbc.update("INSERT INTO subject_catalog_audit(object_type,object_id,actor_user_id,action,before_summary,after_summary,created_at) VALUES (?,?,?,?,?,?,?)",
                type, id, actor, action, before, after, LocalDateTime.now());
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public void removeEmptyStructure(Long subjectId) {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM import_upload WHERE subject_id=?", Long.class, subjectId) > 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM document_import_task WHERE subject_id=?", Long.class, subjectId) > 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM learning_resource WHERE subject_id=?", Long.class, subjectId) > 0)
            throw new BusinessException(ErrorCode.CONFLICT, "该学科存在关联内容，请使用禁用操作");
        if (jdbc.queryForObject("SELECT COUNT(*) FROM subject_application WHERE subject_id=?", Long.class, subjectId) > 0)
            throw new BusinessException(ErrorCode.CONFLICT, "该学科已有审核记录，请使用禁用操作");
        var scoped = categories.findBySubjectId(subjectId);
        for (Category category : scoped) {
            if (jdbc.queryForObject("SELECT COUNT(*) FROM question WHERE category_id=?", Long.class, category.getId()) > 0
                    || jdbc.queryForObject("SELECT COUNT(*) FROM document_import_task WHERE category_id=? OR subject_id=?", Long.class, category.getId(), subjectId) > 0)
                throw new BusinessException(ErrorCode.CONFLICT, "该学科存在关联内容，请使用禁用操作");
        }
        categories.deleteAll(scoped); categories.flush();
        jdbc.update("DELETE FROM subject_name_claim WHERE subject_id=?", subjectId);
    }
}
