package com.example.learning.config;

import com.example.learning.support.TestBackend;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 验证生产 Flyway 脚本可从空库迁移，并可从当前 V14 基线样例升级。
 *
 * <p><b>本类是破坏性的：</b>{@link #resetDatabase()} 会对目标库执行 {@code Flyway.clean()}，
 * 删除其中全部对象。目标库由 {@link TestBackend#migrationJdbcUrl()} 提供，该方法强制库名以
 * {@code _migration_test} 结尾、且不得等于开发库或主测试库；不满足时在建立连接之前就抛出。
 * 使用本地长期容器后，这道守卫是防止误删开发数据的最后一道防线，
 * 回归覆盖见 {@code TestBackendGuardTest}。</p>
 */
class FlywayMigrationIntegrationTest {

    @BeforeEach
    void resetDatabase() {
        Flyway.configure()
                .dataSource(TestBackend.migrationJdbcUrl(),
                        TestBackend.migrationUsername(), TestBackend.migrationPassword())
                .cleanDisabled(false)
                .load()
                .clean();
    }

    @Test
    void migratesAnEmptyMySqlDatabaseThroughTheCurrentSchema() throws Exception {
        Flyway flyway = flyway(null);

        flyway.migrate();

        assertEquals("14", flyway.info().current().getVersion().getVersion());
        try (Connection connection = connection();
             ResultSet resultSet = connection.getMetaData().getColumns(null, null, "question", "source_stored_file_id")) {
            assertEquals(true, resultSet.next(), "V11 的题目来源文件 ID 列必须存在");
        }
    }

    @Test
    void upgradesTheCurrentV14SampleWithoutChangingItsData() throws Exception {
        Flyway baseline = flyway("14");
        baseline.migrate();
        seedV14Sample();

        Flyway latest = flyway(null);
        latest.migrate();

        assertEquals("14", latest.info().current().getVersion().getVersion());
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "select source_stored_file_id from question where id = 3001");
             ResultSet resultSet = statement.executeQuery()) {
            assertEquals(true, resultSet.next());
            assertEquals(2001L, resultSet.getLong(1));
        }
    }

    private Flyway flyway(String target) {
        var configuration = Flyway.configure()
                .dataSource(TestBackend.migrationJdbcUrl(),
                        TestBackend.migrationUsername(), TestBackend.migrationPassword())
                .baselineOnMigrate(true)
                .cleanDisabled(false);
        if (target != null) {
            configuration.target(target);
        }
        return configuration.load();
    }

    private Connection connection() throws Exception {
        return DriverManager.getConnection(TestBackend.migrationJdbcUrl(),
                TestBackend.migrationUsername(), TestBackend.migrationPassword());
    }

    private void seedV14Sample() throws Exception {
        try (Connection connection = connection()) {
            try (PreparedStatement user = connection.prepareStatement(
                    "insert into user (id, created_at, password, role, status, username, deleted, must_change_password, session_version) "
                            + "values (1001, now(6), 'test', 'ROLE_ADMIN', 1, 'migration-admin', 0, 0, 0)")) {
                user.executeUpdate();
            }
            try (PreparedStatement storedFile = connection.prepareStatement(
                    "insert into stored_file (id, owner_user_id, purpose, original_name, storage_key, detected_media_type, "
                            + "size_bytes, sha256, status, created_at, updated_at) "
                            + "values (2001, 1001, 'IMPORT_DOCUMENT', 'sample.pdf', 'migration-sample', 'application/pdf', "
                            + "1, ?, 'SAFE', now(6), now(6))")) {
                storedFile.setString(1, "0".repeat(64));
                storedFile.executeUpdate();
            }
            try (PreparedStatement question = connection.prepareStatement(
                    "insert into question (id, category_id, content, created_at, difficulty, status, type, source_file_url, "
                            + "source_stored_file_id) values (3001, 1, 'migration sample', now(6), 3, 1, 'SINGLE', "
                            + "'stored-file:2001', 2001)")) {
                question.executeUpdate();
            }
        }
    }
}
