package com.example.learning.support;

import com.example.learning.security.AuthUser;
import com.example.learning.user.entity.User;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;

/**
 * W0 统一测试身份夹具。
 *
 * <p>HTTP、Service 与集成测试都从这里取得稳定的匿名以外身份；需要不同 ID 的场景可使用
 * {@link #user(long, String, String)}。SecurityContext 的清理由
 * {@link SecurityContextIsolationExtension} 统一处理。</p>
 */
public final class TestPrincipals {

    public static final long USER_A_ID = 10_001L;
    public static final long USER_B_ID = 10_002L;
    public static final long OWNER_ID = 10_003L;
    public static final long REVIEWER_ID = 10_004L;
    public static final long ADMIN_ID = 10_005L;

    private static final Instant TEST_EXPIRY = Instant.parse("2030-01-01T00:00:00Z");

    private TestPrincipals() {
    }

    public static AuthUser userA() {
        return user(USER_A_ID, "test-user-a", "ROLE_USER");
    }

    public static AuthUser userB() {
        return user(USER_B_ID, "test-user-b", "ROLE_USER");
    }

    public static AuthUser owner() {
        return user(OWNER_ID, "test-owner", "ROLE_USER");
    }

    public static AuthUser reviewer() {
        return user(REVIEWER_ID, "test-reviewer", "ROLE_REVIEWER");
    }

    public static AuthUser admin() {
        return user(ADMIN_ID, "test-admin", "ROLE_ADMIN");
    }

    public static AuthUser user(long id, String username, String role) {
        return new AuthUser(id, username, role, "test-jti-" + id, TEST_EXPIRY, "test-session-" + id);
    }

    /** 为 Repository mock 与真实事务测试创建满足实体约束的用户。 */
    public static User persistedUser(String username, String role) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("test-password-hash");
        user.setRole(role);
        user.setStatus(1);
        user.setDeleted(0);
        user.setMustChangePassword(false);
        user.setSessionVersion(0L);
        return user;
    }

    public static Authentication authentication(AuthUser actor) {
        return new UsernamePasswordAuthenticationToken(actor, "test-token", List.of());
    }

    public static void authenticate(AuthUser actor) {
        SecurityContextHolder.getContext().setAuthentication(authentication(actor));
    }
}
