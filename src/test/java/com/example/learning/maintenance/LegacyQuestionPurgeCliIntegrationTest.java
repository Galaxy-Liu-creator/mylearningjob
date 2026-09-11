package com.example.learning.maintenance;

import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestBackend;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real-MySQL proof for the W0 purge CLI, including a forced mid-transaction rollback. */
@SpringBootTest(properties = {
        "app.jwt.secret=w0-purge-cli-integration-test-key-at-least-32-bytes",
        "app.security.password.pwned-check-enabled=false"
})
class LegacyQuestionPurgeCliIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    private static final long USER_ID = 981001L;
    private static final long CATEGORY_ID = 981101L;
    private static final long KEEPER_FILE_A = 982001L;
    private static final long KEEPER_FILE_B = 982002L;
    private static final long KEEPER_TASK_A = 983001L;
    private static final long KEEPER_TASK_B = 983002L;
    private static final long LEGACY_TASK = 983003L;
    private static final long FIRST_QUESTION = 984001L;
    private static final long LAST_QUESTION = FIRST_QUESTION + 148;
    private static final String LEGACY_URL = "legacy/w0-purge-integration.pdf";
    private static final String BLOCK_TRIGGER = "w0_test_block_purge_audit";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    @TempDir
    Path tempDir;

    private Path selectionFile;
    private Path manifestFile;
    private Path approvalFile;

    @BeforeEach
    void seed() throws Exception {
        assertEquals(0L, count("select count(*) from question"),
                "purge integration test requires an otherwise empty isolated test database");
        jdbc.update("insert into category (id,name,sort) values (?,'purge-test',0)", CATEGORY_ID);
        jdbc.update("insert into user (id,created_at,password,role,status,username,deleted,must_change_password,session_version) "
                + "values (?,now(6),'test','ROLE_ADMIN',1,'w0-purge-actor',0,0,0)", USER_ID);
        insertStoredFile(KEEPER_FILE_A, "w0/keeper-a");
        insertStoredFile(KEEPER_FILE_B, "w0/keeper-b");
        insertTask(KEEPER_TASK_A, KEEPER_FILE_A, null, "keeper-a");
        insertTask(KEEPER_TASK_B, KEEPER_FILE_B, null, "keeper-b");
        insertTask(LEGACY_TASK, null, LEGACY_URL, "legacy");

        for (int index = 0; index < 39; index++) {
            insertQuestion(FIRST_QUESTION + index, KEEPER_FILE_A, "stored-file:" + KEEPER_FILE_A);
        }
        for (int index = 39; index < 78; index++) {
            insertQuestion(FIRST_QUESTION + index, KEEPER_FILE_B, "stored-file:" + KEEPER_FILE_B);
        }
        for (int index = 78; index < 149; index++) {
            insertQuestion(FIRST_QUESTION + index, null, LEGACY_URL);
        }
        long dependencyQuestion = FIRST_QUESTION + 78;
        jdbc.update("insert into review_card (user_id,question_id,due_date,created_at) values (?,?,current_date,now(6))",
                USER_ID, dependencyQuestion);
        jdbc.update("insert into user_favorite (created_at,question_id,user_id) values (now(6),?,?)",
                dependencyQuestion + 1, USER_ID);
        jdbc.update("insert into wrong_question (last_wrong_at,question_id,resolved,user_id,wrong_count) "
                + "values (now(6),?,0,?,1)", dependencyQuestion + 2, USER_ID);
        jdbc.update("insert into answer_record (is_correct,created_at,question_id,user_id) values (0,now(6),?,?)",
                dependencyQuestion + 3, USER_ID);
        jdbc.update("insert into question_ai_explanation (created_at,explanation,question_id) values (now(6),'x',?)",
                dependencyQuestion + 4);
        jdbc.update("insert into question_option (content,label,question_id) values ('x','A',?)",
                dependencyQuestion + 5);

        selectionFile = tempDir.resolve("selection.json");
        manifestFile = tempDir.resolve("manifest.json");
        approvalFile = tempDir.resolve("approval.json");
        writeJson(selectionFile, Map.of(
                "keepStoredFileIds", new long[]{KEEPER_FILE_A, KEEPER_FILE_B},
                "expectedLegacyQuestionCount", 71,
                "expectedKeeperQuestionCount", 78,
                "actorUserId", USER_ID));
    }

    @AfterEach
    void clean() {
        jdbc.execute("drop trigger if exists " + BLOCK_TRIGGER);
        jdbc.update("delete from import_task_audit_log where task_id in (?,?,?)",
                KEEPER_TASK_A, KEEPER_TASK_B, LEGACY_TASK);
        for (String table : new String[]{"review_card", "user_favorite", "wrong_question", "answer_record",
                "question_ai_explanation", "question_option"}) {
            jdbc.update("delete from " + table + " where question_id between ? and ?", FIRST_QUESTION, LAST_QUESTION);
        }
        jdbc.update("delete from question where id between ? and ?", FIRST_QUESTION, LAST_QUESTION);
        jdbc.update("delete from document_import_task where id in (?,?,?)",
                KEEPER_TASK_A, KEEPER_TASK_B, LEGACY_TASK);
        jdbc.update("delete from stored_file where id in (?,?)", KEEPER_FILE_A, KEEPER_FILE_B);
        jdbc.update("delete from user where id=?", USER_ID);
        jdbc.update("delete from category where id=?", CATEGORY_ID);
    }

    @Test
    void dryRunForcedFailureSuccessfulApplyAndIdempotentRetry() throws Exception {
        ProcessResult dryRun = runCli("dry-run", "--selection-file", selectionFile.toString());
        assertEquals(0, dryRun.exitCode(), dryRun.stderr());
        Map<String, Object> manifest = objectMapper.readValue(dryRun.stdout(), new TypeReference<>() {});
        assertEquals(71, ((Number) manifest.get("targetQuestionCount")).intValue());
        assertEquals(78, ((Number) manifest.get("keeperQuestionCount")).intValue());
        assertEquals(1, ((Number) manifest.get("archiveTaskCount")).intValue());
        assertTrue(dryRun.stdout().contains("dataSummarySha256"));
        assertTrue(dryRun.stdout().contains("lockedSelectionSha256"));
        assertTrue(!dryRun.stdout().contains(Long.toString(KEEPER_FILE_A)));
        writeJson(manifestFile, manifest);

        Map<String, Object> approval = new LinkedHashMap<>();
        approval.put("scope", "W0_LEGACY_QUESTION_PURGE");
        approval.put("manifestSha256", manifest.get("manifestSha256"));
        approval.put("approvedAt", Instant.now().toString());
        approval.put("approvedBy", "integration-test");
        approval.put("backupRestoreVerified", true);
        approval.put("writeTrafficStopped", true);
        approval.put("redisPendingCount", 0);
        writeJson(approvalFile, approval);

        jdbc.execute("create trigger " + BLOCK_TRIGGER + " before insert on import_task_audit_log "
                + "for each row signal sqlstate '45000' set message_text='forced rollback'");
        ProcessResult failed = runApply();
        assertEquals(2, failed.exitCode());
        assertTrue(failed.stderr().contains("mysql error 1644"), failed.stderr());
        assertEquals(149L, count("select count(*) from question"));
        assertEquals(1L, count("select count(*) from answer_record where question_id between "
                + (FIRST_QUESTION + 78) + " and " + LAST_QUESTION));
        assertEquals("PUBLISHED", jdbc.queryForObject(
                "select status from document_import_task where id=?", String.class, LEGACY_TASK));
        assertEquals(0L, count("select count(*) from import_task_audit_log where task_id=" + LEGACY_TASK));
        jdbc.execute("drop trigger " + BLOCK_TRIGGER);

        ProcessResult applied = runApply();
        assertEquals(0, applied.exitCode(), applied.stderr());
        assertTrue(applied.stdout().contains("\"status\": \"APPLIED\""));
        assertEquals(78L, count("select count(*) from question"));
        assertEquals(0L, count("select count(*) from question where source_stored_file_id is null"));
        assertEquals("ARCHIVED", jdbc.queryForObject(
                "select status from document_import_task where id=?", String.class, LEGACY_TASK));
        assertEquals(1L, count("select count(*) from import_task_audit_log where task_id=" + LEGACY_TASK));
        assertEquals(2L, count("select count(*) from stored_file where id in ("
                + KEEPER_FILE_A + "," + KEEPER_FILE_B + ")"));

        Path observationBaseline = tempDir.resolve("observation-day-1.json");
        ProcessResult capture = runPythonScript("scripts/w0-observation-check.py", "capture",
                "--selection-file", selectionFile.toString());
        assertEquals(0, capture.exitCode(), capture.stderr());
        assertTrue(capture.stdout().contains("\"legacyUrlMatchedCount\": 0"));
        assertTrue(capture.stdout().contains("\"runtimeFileUrlReadCount\": 0"));
        Files.writeString(observationBaseline, capture.stdout(), StandardCharsets.UTF_8);
        ProcessResult verify = runPythonScript("scripts/w0-observation-check.py", "verify",
                "--selection-file", selectionFile.toString(), "--baseline", observationBaseline.toString());
        assertEquals(0, verify.exitCode(), verify.stderr());
        assertTrue(verify.stdout().contains("\"status\": \"STABLE\""));

        ProcessResult retry = runApply();
        assertEquals(0, retry.exitCode(), retry.stderr());
        assertTrue(retry.stdout().contains("\"status\": \"ALREADY_APPLIED\""));
        assertEquals(1L, count("select count(*) from import_task_audit_log where task_id=" + LEGACY_TASK));
    }

    private ProcessResult runApply() throws Exception {
        return runCli("apply", "--selection-file", selectionFile.toString(),
                "--manifest", manifestFile.toString(), "--backup-evidence", "TEST-RESTORE-001",
                "--approval-file", approvalFile.toString());
    }

    private ProcessResult runCli(String... arguments) throws Exception {
        return runPythonScript("scripts/w0-legacy-question-purge.py", arguments);
    }

    private ProcessResult runPythonScript(String relativeScript, String... arguments) throws Exception {
        String python = System.getProperty("os.name").toLowerCase().contains("win") ? "python" : "python3";
        Path projectRoot = Path.of(System.getProperty("user.dir"));
        String[] command = new String[arguments.length + 2];
        command[0] = python;
        command[1] = projectRoot.resolve(relativeScript).toString();
        System.arraycopy(arguments, 0, command, 2, arguments.length);
        ProcessBuilder builder = new ProcessBuilder(command).directory(projectRoot.toFile());
        URI uri = URI.create(TestBackend.jdbcUrl().substring("jdbc:".length()));
        builder.environment().put("DB_HOST", uri.getHost());
        builder.environment().put("DB_PORT", Integer.toString(uri.getPort()));
        builder.environment().put("DB_NAME", uri.getPath().substring(1));
        builder.environment().put("DB_USERNAME", TestBackend.username());
        builder.environment().put("DB_PASSWORD", TestBackend.password());
        Process process = builder.start();
        String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        return new ProcessResult(process.waitFor(), stdout, stderr);
    }

    private void insertStoredFile(long id, String key) {
        jdbc.update("insert into stored_file (id,owner_user_id,purpose,original_name,storage_key,"
                        + "detected_media_type,size_bytes,sha256,status,created_at,updated_at) "
                        + "values (?,?,'IMPORT_DOCUMENT','keeper.pdf',?,'application/pdf',1,?,'SAFE',now(6),now(6))",
                id, USER_ID, key, "0".repeat(64));
    }

    private void insertTask(long id, Long storedFileId, String fileUrl, String name) {
        jdbc.update("insert into document_import_task (id,owner_user_id,stored_file_id,file_url,version,file_name,"
                        + "import_type,status,created_at) values (?,?,?,?,0,?,'QUESTION_BANK','PUBLISHED',now(6))",
                id, USER_ID, storedFileId, fileUrl, name);
    }

    private void insertQuestion(long id, Long storedFileId, String sourceUrl) {
        jdbc.update("insert into question (id,category_id,content,created_at,difficulty,status,type,"
                        + "source_file_url,source_stored_file_id) values (?,?,?,now(6),3,1,'SINGLE',?,?)",
                id, CATEGORY_ID, "q-" + id, sourceUrl, storedFileId);
    }

    private void writeJson(Path path, Object value) throws IOException {
        objectMapper.writeValue(path.toFile(), value);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private record ProcessResult(int exitCode, String stdout, String stderr) {
    }
}