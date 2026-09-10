package com.example.learning.study.mapper;

import com.example.learning.study.dto.RecordSetGroupVO;
import com.example.learning.study.dto.WrongSetGroupVO;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestStudySetSqlFixture;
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
 * DATA-002：套题分组只使用稳定的 stored_file_id；URL-only 历史题不再参与业务分组。
 *
 * <p>夹具保留 V11 前 URL-only 任务与题目，用来证明运行查询不会再读取或猜测 URL 关联。</p>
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
    /** 第二个稳定来源，唯一已发布 → 应分组。 */
    private static final long SECOND_SOURCE_QUESTION_ID = 9504L;
    /** 来源任务未发布 → 散题。 */
    private static final long UNPUBLISHED_QUESTION_ID = 9505L;
    /** V11 之前的历史题目即便 URL 唯一匹配，也必须归为散题。 */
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

    private TestStudySetSqlFixture fixtures;

    @BeforeEach
    void seedData() {
        fixtures = new TestStudySetSqlFixture(jdbcTemplate, USER_ID);
        fixtures.insertUser("study-set-user");
        fixtures.insertStoredFile(9201L, "unique-source");
        fixtures.insertStoredFile(9202L, "ambiguous-source");
        fixtures.insertStoredFile(9203L, "reviewing-source");

        // V11 之后：带 stored_file_id，file_url 为空。
        fixtures.insertQuestionBankTask(UNIQUE_TASK_ID, 9201L, null, "唯一套题", "PUBLISHED");
        fixtures.insertQuestionBankTask(9302L, 9202L, null, "第二套稳定套题", "PUBLISHED");
        fixtures.insertQuestionBankTask(9304L, 9203L, null, "未发布套题", "REVIEWING");

        // V11 之前：stored_file_id 为空，file_url 有值。
        fixtures.insertQuestionBankTask(LEGACY_MATCHED_TASK_ID, null, LEGACY_MATCHED_URL, "历史套题", "PUBLISHED");
        fixtures.insertQuestionBankTask(9306L, null, LEGACY_AMBIGUOUS_URL, "历史歧义套题 A", "PUBLISHED");
        fixtures.insertQuestionBankTask(9307L, null, LEGACY_AMBIGUOUS_URL, "历史歧义套题 B", "PUBLISHED");

        fixtures.insertQuestion(UNIQUE_QUESTION_ID, 9201L, "stored-file:9201");
        fixtures.insertQuestion(UNGROUPED_QUESTION_ID, null, null);
        fixtures.insertQuestion(LEGACY_ORPHAN_QUESTION_ID, null, "legacy-upload/no-such-task.pdf");
        fixtures.insertQuestion(SECOND_SOURCE_QUESTION_ID, 9202L, "stored-file:9202");
        fixtures.insertQuestion(UNPUBLISHED_QUESTION_ID, 9203L, "stored-file:9203");
        fixtures.insertQuestion(LEGACY_MATCHED_QUESTION_ID, null, LEGACY_MATCHED_URL);
        fixtures.insertQuestion(LEGACY_AMBIGUOUS_QUESTION_ID, null, LEGACY_AMBIGUOUS_URL);

        for (long questionId : List.of(UNIQUE_QUESTION_ID, UNGROUPED_QUESTION_ID, LEGACY_ORPHAN_QUESTION_ID,
                SECOND_SOURCE_QUESTION_ID, UNPUBLISHED_QUESTION_ID, LEGACY_MATCHED_QUESTION_ID,
                LEGACY_AMBIGUOUS_QUESTION_ID)) {
            fixtures.insertAnswerRecordAndWrongQuestion(questionId, questionId == UNIQUE_QUESTION_ID);
        }
    }

    @Test
    void groupsUniqueStoredFileTasksAndKeepsUrlOnlyOrSourcelessQuestionsUngrouped() {
        List<RecordSetGroupVO> recordSets = studySetMapper.selectRecordSets(USER_ID, null);

        assertTrue(recordSets.stream().anyMatch(set -> Long.valueOf(UNIQUE_TASK_ID).equals(set.taskId())
                        && set.recordCount() == 1L && set.correctCount() == 1L),
                "带 stored_file_id 的唯一已发布任务必须成组");
        assertTrue(recordSets.stream().anyMatch(set -> set.taskId() == null && set.recordCount() == 5L),
                "无来源、全部 URL-only 来源与未发布来源共 5 条记录应归入散题");
        assertEquals(3, recordSets.size(), "两个稳定套题组加一个散题组");
    }

    @Test
    void ignoresPreV11FileUrlMatchesInRuntimeGrouping() {
        List<RecordSetGroupVO> recordSets = studySetMapper.selectRecordSets(USER_ID, null);
        List<WrongSetGroupVO> wrongSets = studySetMapper.selectWrongSets(USER_ID, null, null);

        assertTrue(recordSets.stream().noneMatch(set -> Long.valueOf(LEGACY_MATCHED_TASK_ID).equals(set.taskId())));
        assertTrue(wrongSets.stream().noneMatch(set -> Long.valueOf(LEGACY_MATCHED_TASK_ID).equals(set.taskId())));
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
                UNPUBLISHED_QUESTION_ID, LEGACY_MATCHED_QUESTION_ID,
                LEGACY_AMBIGUOUS_QUESTION_ID);

        assertEquals(expectedUngrouped, Set.copyOf(studySetMapper.selectRecordUngroupedQuestionIds(USER_ID, null)));
        assertEquals(expectedUngrouped, Set.copyOf(studySetMapper.selectWrongUngroupedQuestionIds(USER_ID, null)));
    }

}
