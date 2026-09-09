package com.example.learning.study.mapper;

import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestDataNames;
import com.example.learning.support.TestStudySetSqlFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Explicit synthetic scale probe; elapsed values are observations, not a production latency SLO. */
@SpringBootTest(properties = {
        "app.jwt.secret=study-set-scale-review-key-at-least-32-bytes",
        "app.security.password.pwned-check-enabled=false"
})
@Transactional
@EnabledIfEnvironmentVariable(named = "W0_SCALE_REVIEW", matches = "true")
class StudySetScaleIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired StudySetMapper mapper;
    @Autowired org.mybatis.spring.SqlSessionTemplate sqlSession;
    private static final long USER = 818001L;
    private static final long BASE = 1_800_000_000L;

    @Test void oneHundredTasks() { probe(100); }
    @Test void oneThousandTasks() { probe(1000); }
    @Test void tenThousandTasks() { probe(10000); }

    private void probe(int tasks) {
        // Fixed ID range is reserved by this probe; collisions fail, never delete existing rows.
        var fixture = new TestStudySetSqlFixture(jdbc, USER);
        fixture.insertUser(TestDataNames.username("scale-probe"));
        List<Integer> sourceIds = IntStream.range(0, tasks).boxed().toList();
        jdbc.batchUpdate("insert into stored_file (id,owner_user_id,purpose,original_name,storage_key,"
                        + "detected_media_type,size_bytes,sha256,status,created_at,updated_at) "
                        + "values (?,?,'IMPORT_DOCUMENT','synthetic.pdf',?,'application/pdf',1,?,'SAFE',now(6),now(6))",
                sourceIds.stream().filter(i -> i % 2 == 0).toList(), 500, (ps, i) -> {
                    ps.setLong(1, BASE + i); ps.setLong(2, USER);
                    ps.setString(3, "w0-scale-" + i); ps.setString(4, "0".repeat(64));
                });
        jdbc.batchUpdate("insert into document_import_task (id,owner_user_id,stored_file_id,file_url,version,"
                        + "file_name,import_type,status,created_at) values (?,?,?,?,0,?,'QUESTION_BANK','PUBLISHED',now(6))",
                sourceIds, 500, (ps, i) -> {
                    ps.setLong(1, BASE + i); ps.setLong(2, USER);
                    ps.setObject(3, i % 2 == 0 ? BASE + i : null);
                    ps.setString(4, i % 2 == 0 ? null : "legacy/scale-" + i);
                    ps.setString(5, "synthetic-" + i);
                });
        List<Integer> questions = IntStream.range(0, tasks * 10).boxed().toList();
        jdbc.batchUpdate("insert into question (id,category_id,content,created_at,difficulty,status,type,"
                        + "source_file_url,source_stored_file_id) values (?,1,'synthetic',now(6),3,1,'SINGLE',?,?)",
                questions, 500, (ps, i) -> {
                    int source = i / 10;
                    ps.setLong(1, BASE + i);
                    ps.setString(2, source % 2 == 0 ? "stored-file:" + (BASE + source) : "legacy/scale-" + source);
                    ps.setObject(3, source % 2 == 0 ? BASE + source : null);
                });
        jdbc.batchUpdate("insert into answer_record (is_correct,created_at,question_id,user_id) values (0,now(6),?,?)",
                questions, 500, (ps, i) -> { ps.setLong(1, BASE + i); ps.setLong(2, USER); });
        jdbc.batchUpdate("insert into wrong_question (last_wrong_at,question_id,resolved,user_id,wrong_count) values (now(6),?,0,?,1)",
                questions, 500, (ps, i) -> { ps.setLong(1, BASE + i); ps.setLong(2, USER); });
        mapper.selectRecordSets(USER, null); // warm-up
        mapper.selectWrongSets(USER, null, null);
        double[] recordMs = new double[10], wrongMs = new double[10];
        for (int run = 0; run < 10; run++) {
            sqlSession.clearCache(); // measure SQL execution, not the transaction-local MyBatis result cache
            long start = System.nanoTime();
            var records = mapper.selectRecordSets(USER, null);
            recordMs[run] = (System.nanoTime() - start) / 1_000_000.0;
            assertEquals(tasks, records.size());
            assertEquals(tasks * 10L, records.stream().mapToLong(r -> r.recordCount()).sum());
            start = System.nanoTime();
            var wrong = mapper.selectWrongSets(USER, null, null);
            wrongMs[run] = (System.nanoTime() - start) / 1_000_000.0;
            assertEquals(tasks, wrong.size());
            assertEquals(tasks * 10L, wrong.stream().mapToLong(r -> r.wrongCount()).sum());
        }
        Arrays.sort(recordMs); Arrays.sort(wrongMs);
        System.out.printf(java.util.Locale.ROOT,
                "W0_SCALE tasks=%d questions=%d samples=10 recordMedianMs=%.3f recordMaxMs=%.3f wrongMedianMs=%.3f wrongMaxMs=%.3f%n",
                tasks, tasks * 10, recordMs[4], recordMs[9], wrongMs[4], wrongMs[9]);
    }
}
