package com.example.learning.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 误指向开发库的守卫。
 *
 * <p>这不是形式测试：{@code FlywayMigrationIntegrationTest} 会对目标库执行 {@code Flyway.clean()}。
 * 使用本地长期容器后，库名配错等于删除开发数据，因此该守卫是最后一道防线，必须有回归覆盖。</p>
 *
 * <p>用例刻意不依赖 {@code .env}：CI 上没有该文件，{@code DB_NAME} 为空，
 * 但后缀规则仍然生效，断言在两种环境下结论一致。</p>
 */
class TestBackendGuardTest {

    @Test
    void rejectsTheDevelopmentDatabaseName() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> TestBackend.requireIsolatedDatabase("learning_platform", "_test"));

        assertTrue(error.getMessage().contains("learning_platform"),
                "错误消息必须指出是哪个库名被拒绝");
    }

    @Test
    void rejectsAnyNameWithoutTheRequiredSuffix() {
        assertThrows(IllegalStateException.class,
                () -> TestBackend.requireIsolatedDatabase("production_data", "_test"));
        assertThrows(IllegalStateException.class,
                () -> TestBackend.requireIsolatedDatabase("learning_test_backup", "_test"));
    }

    @Test
    void rejectsTheMainTestDatabaseForDestructiveMigrationRuns() {
        // 迁移测试要求更严的后缀：主测试库不得被它 clean()，否则会清掉其他测试迁移好的 schema。
        assertThrows(IllegalStateException.class,
                () -> TestBackend.requireIsolatedDatabase("learning_test", "_migration_test"));
    }

    @Test
    void acceptsProperlyIsolatedTestDatabases() {
        assertEquals("learning_test",
                TestBackend.requireIsolatedDatabase("learning_test", "_test"));
        assertEquals("learning_migration_test",
                TestBackend.requireIsolatedDatabase("learning_migration_test", "_migration_test"));
        // 迁移库同样满足主测试库的后缀要求，不应被主规则误拒。
        assertEquals("learning_migration_test",
                TestBackend.requireIsolatedDatabase("learning_migration_test", "_test"));
    }

    @Test
    void resolvesExplicitTestBackendModeBeforeLegacyHostDetection() {
        assertTrue(TestBackend.resolveExternalContainers("external", "localhost"));
        assertFalse(TestBackend.resolveExternalContainers("testcontainers", "localhost"));
        assertTrue(TestBackend.resolveExternalContainers(null, "localhost"));
        assertFalse(TestBackend.resolveExternalContainers(null, null));
        assertThrows(IllegalStateException.class,
                () -> TestBackend.resolveExternalContainers("external", null));
        assertThrows(IllegalStateException.class,
                () -> TestBackend.resolveExternalContainers("unsupported", "localhost"));
    }

    @Test
    void neverLeaksCredentialsInErrorMessages() {
        String password = TestBackend.setting("DB_PASSWORD");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> TestBackend.requireIsolatedDatabase("learning_platform", "_test"));

        if (password != null) {
            assertTrue(!error.getMessage().contains(password),
                    "守卫的错误消息不得包含口令");
        }
    }
}
