package com.example.learning.admin.service;

import com.example.learning.admin.dto.AdminUserVO;
import com.example.learning.admin.dto.PasswordResetVO;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.PageResult;
import com.example.learning.question.repository.AnswerRecordRepository;
import com.example.learning.security.password.PasswordPolicyService;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminUserService {

    private static final String PASSWORD_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789#&_";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final AnswerRecordRepository answerRecordRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyService passwordPolicyService;
    private final AuthSessionService authSessionService;
    private final SessionVersionService sessionVersionService;

    public AdminUserService(UserRepository userRepository,
                            AnswerRecordRepository answerRecordRepository,
                            PasswordEncoder passwordEncoder,
                            PasswordPolicyService passwordPolicyService,
                            AuthSessionService authSessionService,
                            SessionVersionService sessionVersionService) {
        this.userRepository = userRepository;
        this.answerRecordRepository = answerRecordRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyService = passwordPolicyService;
        this.authSessionService = authSessionService;
        this.sessionVersionService = sessionVersionService;
    }

    /** 5.2.1 用户列表 */
    public PageResult<AdminUserVO> list(String keyword, Integer status, int page, int size) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (keyword != null && !keyword.isBlank()) {
                String like = "%" + keyword.trim() + "%";
                predicates.add(cb.or(cb.like(root.get("username"), like),
                        cb.like(root.get("nickname"), like)));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                query.orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<User> result = userRepository.findAll(spec, PageRequest.of(Math.max(page - 1, 0), size));

        List<Long> ids = result.getContent().stream().map(User::getId).toList();
        Map<Long, Long> answeredCounts = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Object[] row : answerRecordRepository.countGroupByUserIds(ids)) {
                answeredCounts.put((Long) row[0], (Long) row[1]);
            }
        }
        List<AdminUserVO> records = result.getContent().stream()
                .map(u -> new AdminUserVO(u.getId(), u.getUsername(), u.getNickname(), u.getEmail(),
                        u.getRole(), u.getStatus(), answeredCounts.getOrDefault(u.getId(), 0L),
                        u.getCreatedAt()))
                .toList();
        return PageResult.of(records, result.getTotalElements(), page, size);
    }

    /** 5.2.2 封禁/解封（封禁同时踢下线：删 refresh） */
    @Transactional
    public void updateStatus(Long id, Integer status) {
        User user = getUser(id);
        user.setStatus(status);
        revokeSessions(user);
        userRepository.save(user);
        authSessionService.revokeAll(id);
        sessionVersionService.evict(id);
    }

    /** 5.2.3 设置角色 */
    @Transactional
    public void updateRole(Long id, String role) {
        User user = getUser(id);
        user.setRole(role);
        revokeSessions(user);
        userRepository.save(user);
        authSessionService.revokeAll(id);
        sessionVersionService.evict(id);
    }

    /** 5.2.4 重置密码（随机16位，仅此次返回） */
    @Transactional
    public PasswordResetVO resetPassword(Long id) {
        User user = getUser(id);
        StringBuilder builder = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            builder.append(PASSWORD_CHARS.charAt(RANDOM.nextInt(PASSWORD_CHARS.length())));
        }
        String newPassword = builder.toString();
        passwordPolicyService.validatePrivilegedPassword(newPassword, user.getUsername(), user.getNickname(), user.getEmail());
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(true);
        revokeSessions(user);
        userRepository.save(user);
        authSessionService.revokeAll(id);
        sessionVersionService.evict(id);
        return new PasswordResetVO(newPassword);
    }

    private User getUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "用户不存在"));
    }

    private void revokeSessions(User user) {
        user.setSessionVersion((user.getSessionVersion() == null ? 0L : user.getSessionVersion()) + 1);
    }
}
