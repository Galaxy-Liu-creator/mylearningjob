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
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 验证生产 Flyway 脚本可从空库迁移，并可从当前 V14 基线样例升级到当前版本。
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

        assertEquals("14.12", flyway.info().current().getVersion().getVersion());
        try (Connection connection = connection();
             ResultSet resultSet = connection.getMetaData().getColumns(null, null, "question", "source_stored_file_id")) {
            assertEquals(true, resultSet.next(), "V11 的题目来源文件 ID 列必须存在");
        }
        try (Connection connection = connection();
             ResultSet providerCol = connection.getMetaData().getColumns(null, null, "user_ai_provider", "api_key_encrypted");
             ResultSet prefCol = connection.getMetaData().getColumns(null, null, "user_ai_preference", "reasoning_effort");
             ResultSet qaLogCol = connection.getMetaData().getColumns(null, null, "rag_qa_log", "model_label")) {
            assertEquals(true, providerCol.next(), "V14.12 的 user_ai_provider.api_key_encrypted 列必须存在");
            assertEquals(true, prefCol.next(), "V14.12 的 user_ai_preference.reasoning_effort 列必须存在");
            assertEquals(true, qaLogCol.next(), "V14.12 的 rag_qa_log.model_label 列必须存在");
        }
    }

    @Test
    void emailMigrationRejectsNormalizedDuplicatesBeforeChangingUserData() throws Exception {
        flyway("14.7").migrate();
        try (Connection c = connection(); var insert = c.prepareStatement(
                "INSERT INTO `user` (username,password,nickname,email,role,status,deleted,created_at) "
                        + "VALUES (?, 'synthetic', '测试', ?, 'ROLE_USER', 1, 0, NOW())")) {
            insert.setString(1, "email_duplicate_a"); insert.setString(2, " First@Example.test "); insert.executeUpdate();
            insert.setString(1, "email_duplicate_b"); insert.setString(2, "first@example.test"); insert.executeUpdate();
        }
        assertThrows(org.flywaydb.core.api.FlywayException.class, () -> flyway(null).migrate());
        try (Connection c = connection(); var q = c.prepareStatement("SELECT email FROM `user` WHERE username = 'email_duplicate_a'");
             var result = q.executeQuery()) {
            assertEquals(true, result.next());
            assertEquals(" First@Example.test ", result.getString(1));
        }
    }

    @Test
    void phoneMigrationRejectsNormalizedDuplicatesBeforeChangingUserData() throws Exception {
        flyway("14.8").migrate();
        try (Connection c = connection(); var insert = c.prepareStatement(
                "INSERT INTO `user` (username,password,phone,role,status,deleted,created_at) "
                        + "VALUES (?, 'synthetic', ?, 'ROLE_USER', 1, 0, NOW())")) {
            insert.setString(1, "phone_duplicate_a"); insert.setString(2, " 13800000000 "); insert.executeUpdate();
            insert.setString(1, "phone_duplicate_b"); insert.setString(2, "13800000000"); insert.executeUpdate();
        }
        assertThrows(org.flywaydb.core.api.FlywayException.class, () -> flyway(null).migrate());
        try (Connection c = connection(); var q = c.prepareStatement("SELECT phone FROM `user` WHERE username='phone_duplicate_a'");
             var result = q.executeQuery()) {
            assertEquals(true, result.next()); assertEquals(" 13800000000 ", result.getString(1));
        }
    }

    @Test
    void upgradesTheCurrentV14SampleWithoutChangingItsData() throws Exception {
        Flyway baseline = flyway("14");
        baseline.migrate();
        seedV14Sample();

        Flyway latest = flyway(null);
        latest.migrate();

        assertEquals("14.12", latest.info().current().getVersion().getVersion());
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "select source_stored_file_id from question where id = 3001");
             ResultSet resultSet = statement.executeQuery()) {
            assertEquals(true, resultSet.next());
            assertEquals(2001L, resultSet.getLong(1));
        }
        try (Connection connection = connection();
             PreparedStatement first = connection.prepareStatement(
                     "insert into security_operation_audit (operation_type,status,target_username,operator_identifier,"
                             + "approval_reference,reason,started_at) values ('ADMIN_PASSWORD_RECOVERY','STARTED',"
                             + "'migration-admin','operator','SEC-MIGRATION-1','test',now(6))")) {
            assertEquals(1, first.executeUpdate());
        }
        try (Connection connection = connection();
             PreparedStatement duplicateApproval = connection.prepareStatement(
                     "insert into security_operation_audit (operation_type,status,target_username,operator_identifier,"
                             + "approval_reference,reason,started_at) values ('ADMIN_PASSWORD_RECOVERY','STARTED',"
                             + "'migration-admin','operator','SEC-MIGRATION-1','test',now(6))")) {
            assertThrows(java.sql.SQLException.class, duplicateApproval::executeUpdate,
                    "V14.5 必须在数据库层拒绝重复审批引用");
        }
        try (Connection connection = connection();
             PreparedStatement legacyRun = connection.prepareStatement(
                     "select lease_owner from file_cleanup_run where id=5001");
             ResultSet resultSet = legacyRun.executeQuery()) {
            assertEquals(true, resultSet.next());
            assertEquals("legacy", resultSet.getString(1), "V14.6 必须兼容并回填既有清理运行记录");
        }
        try (Connection connection = connection();
             PreparedStatement acquire = connection.prepareStatement(
                     "update file_cleanup_control set lease_owner='migration-instance',"
                             + "lease_expires_at=timestampadd(minute,5,now(6)),lease_heartbeat_at=now(6) "
                             + "where id=1 and enabled=1 and lease_owner is null")) {
            assertEquals(1, acquire.executeUpdate(), "V14.6 必须允许数据库条件更新原子领取租约");
        }
        try (Connection connection = connection();
             PreparedStatement archive = connection.prepareStatement(
                     "update document_import_task set status='ARCHIVED' where id=4001")) {
            assertEquals(1, archive.executeUpdate(), "V14.1 必须允许持久化 ARCHIVED");
        }
        try (Connection connection = connection();
             PreparedStatement duplicate = connection.prepareStatement(
                     "insert into document_import_task (id,owner_user_id,stored_file_id,version,file_name,import_type,status,created_at) "
                             + "values (4002,1001,2001,0,'duplicate.pdf','QUESTION_BANK','UPLOADED',now(6))")) {
            assertThrows(java.sql.SQLException.class, duplicate::executeUpdate,
                    "V14.4 必须在数据库层拒绝同一 stored_file_id 的第二个任务");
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
            try (PreparedStatement task = connection.prepareStatement(
                    "insert into document_import_task (id,owner_user_id,stored_file_id,version,file_name,import_type,status,created_at) "
                            + "values (4001,1001,2001,0,'sample.pdf','QUESTION_BANK','PUBLISHED',now(6))")) {
                task.executeUpdate();
            }
            try (PreparedStatement question = connection.prepareStatement(
                    "insert into question (id, category_id, content, created_at, difficulty, status, type, source_file_url, "
                            + "source_stored_file_id) values (3001, 1, 'migration sample', now(6), 3, 1, 'SINGLE', "
                            + "'stored-file:2001', 2001)")) {
                question.executeUpdate();
            }
            try (PreparedStatement cleanupRun = connection.prepareStatement(
                    "insert into file_cleanup_run (id,dry_run,run_status,candidate_count,protected_count,deleted_count,"
                            + "failed_count,candidate_bytes,protected_bytes,reclaimed_bytes,started_at) "
                            + "values (5001,1,'COMPLETED',0,0,0,0,0,0,0,now(6))")) {
                cleanupRun.executeUpdate();
            }
        }
    }
}
