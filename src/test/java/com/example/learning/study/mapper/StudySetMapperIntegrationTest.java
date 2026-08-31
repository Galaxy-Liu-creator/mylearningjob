package com.example.learning.study.mapper;

import com.example.learning.study.dto.RecordSetGroupVO;
import com.example.learning.study.dto.WrongSetGroupVO;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DATA-002：套题分组以 stored_file_id 为主关联，并保留 V11 之前历史数据的 URL 兼容关联。
 *
 * <p>夹具覆盖两种任务形态：V11 之后的任务带 stored_file_id、file_url 为空；
 * V11 之前的任务 stored_file_id 为空、file_url 有值（V1 建表时该列为 NOT NULL）。
 * 后者必须仍能正确分组——它们在本次整改前就是分组正确的，不得因改造退化为散题。</p>
 */
@SpringBootTest(properties = {
        "app.jwt.secret=study-set-mapper-integration-test-key-at-least-32-bytes",
        "app.security.password.pwned-check-enabled=false"
})
@Transactional
class StudySetMapperIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    private static final long USER_ID = 9101L;

    /** 带 stored_file_id 的新任务，唯一已发布 → 应分组。 */
    private static final long UNIQUE_QUESTION_ID = 9501L;
    /** 既无 stored_file_id 也无 source_file_url → 散题。 */
    private static final long UNGROUPED_QUESTION_ID = 9502L;
    /** 只有历史 URL，且没有任何任务能匹配 → 散题。 */
    private static final long LEGACY_ORPHAN_QUESTION_ID = 9503L;
    /** 一个 stored_file 对应两个已发布任务 → 散题（不猜测归属）。 */
    private static final long AMBIGUOUS_QUESTION_ID = 9504L;
    /** 来源任务未发布 → 散题。 */
    private static final long UNPUBLISHED_QUESTION_ID = 9505L;
    /** V11 之前的历史题目，可经 file_url 唯一匹配已发布任务 → 必须分组。 */
    private static final long LEGACY_MATCHED_QUESTION_ID = 9506L;
    /** V11 之前的历史题目，同一 file_url 对应两个已发布任务 → 散题。 */
    private static final long LEGACY_AMBIGUOUS_QUESTION_ID = 9507L;

    private static final long UNIQUE_TASK_ID = 9301L;
    private static final long LEGACY_MATCHED_TASK_ID = 9305L;

    private static final String LEGACY_MATCHED_URL = "legacy-upload/history-source.pdf";
    private static final String LEGACY_AMBIGUOUS_URL = "legacy-upload/ambiguous-source.pdf";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StudySetMapper studySetMapper;

    @BeforeEach
    void seedData() {
        jdbcTemplate.update("insert into user (id, created_at, password, role, status, username, deleted, must_change_password, session_version) "
                        + "values (?, now(6), 'test', 'ROLE_USER', 1, 'study-set-user', 0, 0, 0)", USER_ID);
        insertStoredFile(9201L, "unique-source");
        insertStoredFile(9202L, "ambiguous-source");
        insertStoredFile(9203L, "reviewing-source");

        // V11 之后：带 stored_file_id，file_url 为空。
        insertTask(UNIQUE_TASK_ID, 9201L, null, "唯一套题", "PUBLISHED");
        insertTask(9302L, 9202L, null, "歧义套题 A", "PUBLISHED");
        insertTask(9303L, 9202L, null, "歧义套题 B", "PUBLISHED");
        insertTask(9304L, 9203L, null, "未发布套题", "REVIEWING");

        // V11 之前：stored_file_id 为空，file_url 有值。
        insertTask(LEGACY_MATCHED_TASK_ID, null, LEGACY_MATCHED_URL, "历史套题", "PUBLISHED");
        insertTask(9306L, null, LEGACY_AMBIGUOUS_URL, "历史歧义套题 A", "PUBLISHED");
        insertTask(9307L, null, LEGACY_AMBIGUOUS_URL, "历史歧义套题 B", "PUBLISHED");

        insertQuestion(UNIQUE_QUESTION_ID, 9201L, "stored-file:9201");
        insertQuestion(UNGROUPED_QUESTION_ID, null, null);
        insertQuestion(LEGACY_ORPHAN_QUESTION_ID, null, "legacy-upload/no-such-task.pdf");
        insertQuestion(AMBIGUOUS_QUESTION_ID, 9202L, "stored-file:9202");
        insertQuestion(UNPUBLISHED_QUESTION_ID, 9203L, "stored-file:9203");
        insertQuestion(LEGACY_MATCHED_QUESTION_ID, null, LEGACY_MATCHED_URL);
        insertQuestion(LEGACY_AMBIGUOUS_QUESTION_ID, null, LEGACY_AMBIGUOUS_URL);

        for (long questionId : List.of(UNIQUE_QUESTION_ID, UNGROUPED_QUESTION_ID, LEGACY_ORPHAN_QUESTION_ID,
                AMBIGUOUS_QUESTION_ID, UNPUBLISHED_QUESTION_ID, LEGACY_MATCHED_QUESTION_ID,
                LEGACY_AMBIGUOUS_QUESTION_ID)) {
            jdbcTemplate.update("insert into answer_record (is_correct, created_at, question_id, user_id) "
                    + "values (?, now(6), ?, ?)", questionId == UNIQUE_QUESTION_ID, questionId, USER_ID);
            jdbcTemplate.update("insert into wrong_question (last_wrong_at, question_id, resolved, user_id, wrong_count) "
                    + "values (now(6), ?, 0, ?, 1)", questionId, USER_ID);
        }
    }

    @Test
    void groupsNewStoredFileTasksAndKeepsAmbiguousOrSourcelessQuestionsUngrouped() {
        List<RecordSetGroupVO> recordSets = studySetMapper.selectRecordSets(USER_ID, null);

        assertTrue(recordSets.stream().anyMatch(set -> Long.valueOf(UNIQUE_TASK_ID).equals(set.taskId())
                        && set.recordCount() == 1L && set.correctCount() == 1L),
                "带 stored_file_id 的唯一已发布任务必须成组");
        assertTrue(recordSets.stream().anyMatch(set -> set.taskId() == null && set.recordCount() == 5L),
                "无来源、URL 孤儿、两类歧义与未发布来源共 5 条记录应归入散题");
        assertEquals(3, recordSets.size(), "两个套题组加一个散题组");
    }

    /** 回归用例：V11 之前的历史套题在改造前分组正确，改造后不得退化为散题。 */
    @Test
    void keepsPreV11LegacyTasksGroupedThroughTheFileUrlCompatibilityBranch() {
        List<RecordSetGroupVO> recordSets = studySetMapper.selectRecordSets(USER_ID, null);
        List<WrongSetGroupVO> wrongSets = studySetMapper.selectWrongSets(USER_ID, null, null);

        assertTrue(recordSets.stream().anyMatch(set -> Long.valueOf(LEGACY_MATCHED_TASK_ID).equals(set.taskId())
                        && set.recordCount() == 1L && set.correctCount() == 0L),
                "stored_file_id 为空、file_url 唯一匹配的历史任务必须仍然成组");
        assertTrue(wrongSets.stream().anyMatch(set -> Long.valueOf(LEGACY_MATCHED_TASK_ID).equals(set.taskId())
                        && set.wrongCount() == 1L),
                "错题分组同样适用历史兼容关联");
    }

    @Test
    void wrongSetsUseTheSameGroupingRuleAsRecordSets() {
        List<WrongSetGroupVO> wrongSets = studySetMapper.selectWrongSets(USER_ID, null, null);

        assertEquals(3, wrongSets.size());
        assertTrue(wrongSets.stream().anyMatch(set -> Long.valueOf(UNIQUE_TASK_ID).equals(set.taskId())
                && set.wrongCount() == 1L));
        assertTrue(wrongSets.stream().anyMatch(set -> set.taskId() == null && set.wrongCount() == 5L));
    }

    @Test
    void ungroupedQueriesReturnOnlyQuestionsWithoutOneUniquePublishedTask() {
        Set<Long> expectedUngrouped = Set.of(UNGROUPED_QUESTION_ID, LEGACY_ORPHAN_QUESTION_ID,
                AMBIGUOUS_QUESTION_ID, UNPUBLISHED_QUESTION_ID, LEGACY_AMBIGUOUS_QUESTION_ID);

        assertEquals(expectedUngrouped, Set.copyOf(studySetMapper.selectRecordUngroupedQuestionIds(USER_ID, null)));
        assertEquals(expectedUngrouped, Set.copyOf(studySetMapper.selectWrongUngroupedQuestionIds(USER_ID, null)));
    }

    private void insertStoredFile(long id, String storageKey) {
        jdbcTemplate.update("insert into stored_file (id, owner_user_id, purpose, original_name, storage_key, "
                        + "detected_media_type, size_bytes, sha256, status, created_at, updated_at) "
                        + "values (?, ?, 'IMPORT_DOCUMENT', ?, ?, 'application/pdf', 1, ?, 'SAFE', now(6), now(6))",
                id, USER_ID, storageKey + ".pdf", storageKey, "0".repeat(64));
    }

    private void insertTask(long id, Long storedFileId, String fileUrl, String fileName, String status) {
        jdbcTemplate.update("insert into document_import_task (id, owner_user_id, stored_file_id, file_url, version, "
                        + "file_name, import_type, status, created_at) "
                        + "values (?, ?, ?, ?, 0, ?, 'QUESTION_BANK', ?, now(6))",
                id, USER_ID, storedFileId, fileUrl, fileName, status);
    }

    private void insertQuestion(long id, Long sourceStoredFileId, String sourceFileUrl) {
        jdbcTemplate.update("insert into question (id, category_id, content, created_at, difficulty, status, type, "
                        + "source_file_url, source_stored_file_id) values (?, 1, ?, now(6), 3, 1, 'SINGLE', ?, ?)",
                id, "question-" + id, sourceFileUrl, sourceStoredFileId);
    }
}
