package com.example.learning.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 验证生产 Flyway 脚本可从空库迁移，并可从当前 V14 基线样例升级。 */
@Testcontainers
class FlywayMigrationIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("migration_test")
            .withUsername("learning")
            .withPassword("learning");

    @BeforeEach
    void resetDatabase() {
        Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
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
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .baselineOnMigrate(true)
                .cleanDisabled(false);
        if (target != null) {
            configuration.target(target);
        }
        return configuration.load();
    }

    private Connection connection() throws Exception {
        return DriverManager.getConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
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
