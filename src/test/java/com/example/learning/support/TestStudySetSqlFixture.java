package com.example.learning.support;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 真实 MySQL Mapper 测试共用的用户、文件、导入任务、题目和答题/错题夹具。
 * 调用者必须在事务测试中使用，或按自己的生命周期显式清理。
 */
public final class TestStudySetSqlFixture {

    private final JdbcTemplate jdbcTemplate;
    private final long userId;

    public TestStudySetSqlFixture(JdbcTemplate jdbcTemplate, long userId) {
        this.jdbcTemplate = jdbcTemplate;
        this.userId = userId;
    }

    public void insertUser(String username) {
        jdbcTemplate.update("insert into user (id, created_at, password, role, status, username, deleted, must_change_password, session_version) "
                        + "values (?, now(6), 'test', 'ROLE_USER', 1, ?, 0, 0, 0)",
                userId, username);
    }

    public void insertStoredFile(long id, String storageKey) {
        jdbcTemplate.update("insert into stored_file (id, owner_user_id, purpose, original_name, storage_key, "
                        + "detected_media_type, size_bytes, sha256, status, created_at, updated_at) "
                        + "values (?, ?, 'IMPORT_DOCUMENT', ?, ?, 'application/pdf', 1, ?, 'SAFE', now(6), now(6))",
                id, userId, storageKey + ".pdf", storageKey, "0".repeat(64));
    }

    public void insertQuestionBankTask(long id, Long storedFileId, String fileUrl, String fileName, String status) {
        jdbcTemplate.update("insert into document_import_task (id, owner_user_id, stored_file_id, file_url, version, "
                        + "file_name, import_type, status, created_at) "
                        + "values (?, ?, ?, ?, 0, ?, 'QUESTION_BANK', ?, now(6))",
                id, userId, storedFileId, fileUrl, fileName, status);
    }

    public void insertQuestion(long id, Long sourceStoredFileId, String sourceFileUrl) {
        jdbcTemplate.update("insert into question (id, category_id, content, created_at, difficulty, status, type, "
                        + "source_file_url, source_stored_file_id) values (?, 1, ?, now(6), 3, 1, 'SINGLE', ?, ?)",
                id, "question-" + id, sourceFileUrl, sourceStoredFileId);
    }

    public void insertAnswerRecordAndWrongQuestion(long questionId, boolean correct) {
        jdbcTemplate.update("insert into answer_record (is_correct, created_at, question_id, user_id) "
                + "values (?, now(6), ?, ?)", correct, questionId, userId);
        jdbcTemplate.update("insert into wrong_question (last_wrong_at, question_id, resolved, user_id, wrong_count) "
                + "values (now(6), ?, 0, ?, 1)", questionId, userId);
    }
}
