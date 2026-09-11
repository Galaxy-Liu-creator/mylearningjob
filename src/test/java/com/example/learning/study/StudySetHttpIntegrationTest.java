package com.example.learning.study;

import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestPrincipals;
import com.example.learning.support.TestStudySetSqlFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** W0.5: real Controller/Service/MyBatis/JPA and security chain; injected test identity, not JWT issuance. */
@SpringBootTest(properties = {
        "app.jwt.secret=study-set-http-review-key-at-least-32-bytes",
        "app.security.password.pwned-check-enabled=false"
})
@AutoConfigureMockMvc
@Transactional
class StudySetHttpIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    private static final long USER = 819001L;
    private static final long OTHER = 819002L;
    private static final long FILE = 819101L;
    private static final long NEW_TASK = 819201L;
    private static final long OLD_TASK = 819202L;
    private static final long NEW_QUESTION = 819301L;
    private static final long OLD_QUESTION = 819302L;
    private static final long ORPHAN_QUESTION = 819303L;

    @Autowired MockMvc http;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        var fixture = new TestStudySetSqlFixture(jdbc, USER);
        fixture.insertUser(com.example.learning.support.TestDataNames.username("w0-http-owner"));
        new TestStudySetSqlFixture(jdbc, OTHER).insertUser(com.example.learning.support.TestDataNames.username("w0-http-other"));
        fixture.insertStoredFile(FILE, "w0-http-source");
        fixture.insertQuestionBankTask(NEW_TASK, FILE, null, "new-set", "PUBLISHED");
        fixture.insertQuestionBankTask(OLD_TASK, null, "legacy/http-source.pdf", "old-set", "PUBLISHED");
        fixture.insertQuestion(NEW_QUESTION, FILE, "stored-file:" + FILE);
        fixture.insertQuestion(OLD_QUESTION, null, "legacy/http-source.pdf");
        fixture.insertQuestion(ORPHAN_QUESTION, null, "legacy/no-task.pdf");
        for (long id : new long[]{NEW_QUESTION, OLD_QUESTION, ORPHAN_QUESTION}) {
            fixture.insertAnswerRecordAndWrongQuestion(id, false);
        }
    }

    @Test
    void recordsSummaryAndDrilldownAgreeForNewLegacyAndOrphanQuestions() throws Exception {
        verifyGrouping("records", "recordCount");
    }

    @Test
    void wrongSummaryAndDrilldownAgreeForNewLegacyAndOrphanQuestions() throws Exception {
        verifyGrouping("wrong-questions", "wrongCount");
    }

    @Test
    void anotherUserCannotReadTheOwnersHistoryEvenWithKnownTaskId() throws Exception {
        for (String path : new String[]{"records", "wrong-questions"}) {
            http.perform(get("/api/study/" + path + "/sets").with(authentication(
                            TestPrincipals.authentication(TestPrincipals.user(OTHER, "other", "ROLE_USER")))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
            http.perform(get("/api/study/" + path).param("taskId", Long.toString(NEW_TASK))
                            .with(authentication(TestPrincipals.authentication(
                                    TestPrincipals.user(OTHER, "other", "ROLE_USER")))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        }
    }

    @Test
    void anonymousSummaryIsRejected() throws Exception {
        http.perform(get("/api/study/records/sets")).andExpect(status().isUnauthorized());
        http.perform(get("/api/study/wrong-questions/sets")).andExpect(status().isUnauthorized());
    }

    private void verifyGrouping(String path, String countField) throws Exception {
        var actor = TestPrincipals.authentication(TestPrincipals.user(USER, "owner", "ROLE_USER"));
        http.perform(get("/api/study/" + path + "/sets").with(authentication(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[?(@.taskId == " + NEW_TASK + ")]." + countField)
                        .value(org.hamcrest.Matchers.contains(1)))
                .andExpect(jsonPath("$.data[?(@.taskId == null)]." + countField)
                        .value(org.hamcrest.Matchers.contains(2)));
        http.perform(get("/api/study/" + path).param("taskId", Long.toString(NEW_TASK))
                        .with(authentication(actor)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].questionId").value(NEW_QUESTION));
        http.perform(get("/api/study/" + path).param("taskId", Long.toString(OLD_TASK))
                        .with(authentication(actor)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        http.perform(get("/api/study/" + path).param("ungrouped", "true").with(authentication(actor)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[?(@.questionId == " + OLD_QUESTION + ")]").isNotEmpty())
                .andExpect(jsonPath("$.data.records[?(@.questionId == " + ORPHAN_QUESTION + ")]").isNotEmpty());
    }
}
