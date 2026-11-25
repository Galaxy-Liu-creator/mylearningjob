package com.example.learning.assistant.retrieve;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * FulltextRetriever 单元测试：覆盖 SQL 隔离门禁不变量、富文本/选项格式化与关键词智能摘录。
 */
@ExtendWith(MockitoExtension.class)
class FulltextRetrieverTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private FulltextRetriever retriever;

    @BeforeEach
    void setUp() {
        retriever = new FulltextRetriever(jdbcTemplate, new ObjectMapper());
    }

    @Test
    void candidateSql_enforcesPublishedChunkGateRichBlockIndexOptionSearchAndStrictSubjectIsolation() {
        String sql = FulltextRetriever.CANDIDATE_SQL;
        // 1. 富文本讲义全文索引列覆盖
        assertTrue(sql.contains("MATCH(b.title, b.summary, b.content_markdown, b.key_points_json, b.examples_json, b.worked_examples_json)"));
        // 2. CHUNK 强制 PUBLISHED 且关联资源/题目仍存活
        assertTrue(sql.contains("t.status = 'PUBLISHED'"));
        assertTrue(sql.contains("r.task_id = t.id"));
        assertTrue(sql.contains("r.status = 'PUBLISHED'"));
        assertTrue(sql.contains("q.source_stored_file_id = t.stored_file_id"));
        // 3. QUESTION 纳入 question_option 检索
        assertTrue(sql.contains("FROM question_option o"));
        assertTrue(sql.contains("MATCH(o.content) AGAINST(? IN NATURAL LANGUAGE MODE)"));
        // 4. QUESTION 排除其他学科套题，并优先按套题与 category.subject_id 归属，兼容仅限无歧义历史根分类
        assertTrue(sql.contains("other_t.subject_id <> ?"));
        assertTrue(sql.contains("own_t.subject_id = ?"));
        assertTrue(sql.contains("WHERE c1.subject_id = ?"));
        assertTrue(sql.contains("AND root.subject_id IS NULL"));
        assertTrue(sql.contains("SELECT 1 FROM subject dup"));
    }

    @Test
    void retrieve_guardsBlankQueryAndInvalidArgs() {
        assertTrue(retriever.retrieve(null, "TCP", 6).isEmpty());
        assertTrue(retriever.retrieve(1L, "   ", 6).isEmpty());
        assertTrue(retriever.retrieve(1L, "TCP", 0).isEmpty());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void formatBlockText_includesRichMarkdownKeyPointsAndWorkedExamples() {
        String formatted = retriever.formatBlockText(
                "TCP 拥塞控制",
                "介绍慢开始与拥塞避免机制",
                "[\"慢开始指数增长\", \"拥塞避免线性增长\"]",
                "当 `cwnd < ssthresh` 时执行慢开始；达到阈值后进入拥塞避免。",
                "[{\"title\":\"例1\",\"prompt\":\"初始 cwnd=1，ssthresh=8，第4轮是多少？\",\"solution\":\"1->2->4->8\",\"answer\":\"8\"}]",
                "[\"旧示例\"]"
        );

        assertTrue(formatted.contains("TCP 拥塞控制"));
        assertTrue(formatted.contains("【核心要点】"));
        assertTrue(formatted.contains("- 慢开始指数增长"));
        assertTrue(formatted.contains("【原理解析】"));
        assertTrue(formatted.contains("cwnd < ssthresh"));
        assertTrue(formatted.contains("【典型例题】"));
        assertTrue(formatted.contains("初始 cwnd=1"));
        assertTrue(formatted.contains("答案：8"));
        // 有典型例题时不再重复拼旧示例
        assertFalse(formatted.contains("【示例】"));
    }

    @Test
    void formatQuestionText_includesOptionsForChoiceQuestions_andOmitsForEssay() {
        String choice = retriever.formatQuestionText(
                "以下哪个协议工作在传输层？",
                List.of("A. HTTP", "B. TCP", "C. IP", "D. ARP"),
                "B",
                null,
                "TCP 提供面向连接的可靠传输服务。"
        );
        assertTrue(choice.contains("【选项】"));
        assertTrue(choice.contains("B. TCP"));
        assertTrue(choice.contains("【答案】B"));
        assertTrue(choice.contains("【解析】TCP 提供面向连接的可靠传输服务。"));

        String essay = retriever.formatQuestionText(
                "简述三次握手过程。",
                List.of(),
                null,
                "SYN -> SYN+ACK -> ACK",
                "确保双向通信能力。"
        );
        assertFalse(essay.contains("【选项】"));
        assertTrue(essay.contains("【答案】SYN -> SYN+ACK -> ACK"));
    }

    @Test
    void excerptAroundMatch_centersOnDeepKeywordAndPreservesTitleForBlocks() {
        String filler = "基础背景描述内容。".repeat(250); // > 2200 chars
        String richBlock = "进程调度与死锁\n" + filler + "\n银行家算法在分配资源前先做安全性检查。";

        String excerpt = FulltextRetriever.excerptAroundMatch(richBlock, "银行家算法 安全性", 600, true);

        assertTrue(excerpt.startsWith("进程调度与死锁\n…"), "应保留板块标题作为首行上下文");
        assertTrue(excerpt.contains("银行家算法在分配资源前先做安全性检查"), "应开窗保留深处命中的关键词段落");
        assertTrue(excerpt.length() <= 620);

        String chunk = filler + "临界区互斥访问需满足空闲让进原则。" + filler;
        String chunkExcerpt = FulltextRetriever.excerptAroundMatch(chunk, "空闲让进", 500, false);
        assertTrue(chunkExcerpt.startsWith("…"));
        assertTrue(chunkExcerpt.contains("空闲让进原则"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void retrieve_bindsAll18ParametersAndHydratesCandidatesInScoreOrder() throws Exception {
        String q = "B+ 树 叶子节点";
        long sid = 5L;
        int topK = 6;
        // 模拟候选查询返回 1 条 QUESTION（高分）+ 1 条 BLOCK（次高分），严格断言 18 个 SQL 参数位置与类型
        when(jdbcTemplate.query(eq(FulltextRetriever.CANDIDATE_SQL), any(RowMapper.class),
                eq(q), eq(sid), eq(q),
                eq(q), eq(sid), eq(sid), eq(q),
                eq(q), eq(q), eq(q), eq(q),
                eq(sid), eq(sid), eq(sid), eq(sid), eq(sid), eq(sid),
                eq(topK)))
                .thenAnswer(inv -> {
                    RowMapper<Object> mapper = inv.getArgument(1);
                    ResultSet rs1 = mock(ResultSet.class);
                    when(rs1.getString("source_type")).thenReturn("QUESTION");
                    when(rs1.getLong("source_id")).thenReturn(30L);
                    when(rs1.getObject("resource_id")).thenReturn(null);
                    when(rs1.getString("title")).thenReturn("关于 B+ 树的说法正确的是？");
                    when(rs1.getDouble("score")).thenReturn(9.5);

                    ResultSet rs2 = mock(ResultSet.class);
                    when(rs2.getString("source_type")).thenReturn("BLOCK");
                    when(rs2.getLong("source_id")).thenReturn(10L);
                    when(rs2.getObject("resource_id")).thenReturn(2L);
                    when(rs2.getLong("resource_id")).thenReturn(2L);
                    when(rs2.getString("title")).thenReturn("B+ 树索引原理");
                    when(rs2.getDouble("score")).thenReturn(7.2);

                    return List.of(mapper.mapRow(rs1, 0), mapper.mapRow(rs2, 1));
                });

        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            RowCallbackHandler handler = inv.getArgument(1);
            ResultSet rs = mock(ResultSet.class);
            if (sql.contains("FROM learning_resource_block")) {
                when(rs.getLong("id")).thenReturn(10L);
                when(rs.getString("title")).thenReturn("B+ 树索引原理");
                when(rs.getString("summary")).thenReturn("叶子节点顺序链接");
                when(rs.getString("key_points_json")).thenReturn("[\"范围查询高效\"]");
                when(rs.getString("content_markdown")).thenReturn("所有数据记录均存于叶子节点。");
                when(rs.getString("worked_examples_json")).thenReturn(null);
                when(rs.getString("examples_json")).thenReturn(null);
                handler.processRow(rs);
            } else if (sql.contains("FROM question_option")) {
                when(rs.getLong("question_id")).thenReturn(30L);
                when(rs.getString("label")).thenReturn("A");
                when(rs.getString("content")).thenReturn("叶子节点形成有序链表");
                handler.processRow(rs);
            } else if (sql.contains("FROM question")) {
                when(rs.getLong("id")).thenReturn(30L);
                when(rs.getString("content")).thenReturn("关于 B+ 树的说法正确的是？");
                when(rs.getString("answer")).thenReturn("A");
                when(rs.getString("reference_answer")).thenReturn(null);
                when(rs.getString("analysis")).thenReturn("B+ 树适合范围扫描");
                handler.processRow(rs);
            }
            return null;
        }).when(jdbcTemplate).query(anyString(), any(RowCallbackHandler.class), any(Object.class));

        List<Snippet> snippets = retriever.retrieve(sid, q, topK);

        assertEquals(2, snippets.size());
        assertEquals("QUESTION", snippets.get(0).sourceType());
        assertTrue(snippets.get(0).text().contains("【选项】"));
        assertTrue(snippets.get(0).text().contains("A. 叶子节点形成有序链表"));
        assertEquals("BLOCK", snippets.get(1).sourceType());
        assertEquals(2L, snippets.get(1).resourceId());
        assertTrue(snippets.get(1).text().contains("所有数据记录均存于叶子节点"));

        // 校验候选 SQL 占位符数量与实际传入参数数量严格一致（18 个）
        long placeholderCount = FulltextRetriever.CANDIDATE_SQL.chars().filter(ch -> ch == '?').count();
        assertEquals(18, placeholderCount, "CANDIDATE_SQL 占位符数量必须为 18");
    }

    @Test
    void buildScopedCandidateSql_isolatesSelectedResourcesAndQuestionSetsStrictly() {
        String resourceOnlySql = FulltextRetriever.buildScopedCandidateSql(
                new RetrievalScope(List.of(10L, 11L), List.of()));
        assertTrue(resourceOnlySql.contains("FROM learning_resource_block b"));
        assertTrue(resourceOnlySql.contains("AND r.id IN (?,?)"));
        assertTrue(resourceOnlySql.contains("AND r.status = 'PUBLISHED'"));
        assertFalse(resourceOnlySql.contains("FROM question q1"));

        String setOnlySql = FulltextRetriever.buildScopedCandidateSql(
                new RetrievalScope(List.of(), List.of(20L)));
        assertTrue(setOnlySql.contains("FROM question q1"));
        assertTrue(setOnlySql.contains("AND t.import_type = 'QUESTION_BANK'"));
        assertTrue(setOnlySql.contains("AND t.id IN (?)"));
        assertFalse(setOnlySql.contains("FROM learning_resource_block b"));

        String mixedSql = FulltextRetriever.buildScopedCandidateSql(
                new RetrievalScope(List.of(10L), List.of(20L)));
        assertTrue(mixedSql.contains("FROM learning_resource_block b"));
        assertTrue(mixedSql.contains("FROM question q1"));
        assertTrue(mixedSql.contains("UNION ALL"));

        // 严格校验各分支占位符数量与参数绑定数量一致：
        // resourceOnly (R=2): (3+2) + (4+2) + 1(LIMIT) = 12
        assertEquals(12, resourceOnlySql.chars().filter(ch -> ch == '?').count());
        // setOnly (Q=1): (5+1) + 1(LIMIT) = 7
        assertEquals(7, setOnlySql.chars().filter(ch -> ch == '?').count());
        // mixed (R=1, Q=1): (3+1) + (4+1) + (5+1) + 1(LIMIT) = 16
        assertEquals(16, mixedSql.chars().filter(ch -> ch == '?').count());
    }

    @Test
    void retrieveScoped_whenQuestionSetFulltextZeroHit_loadsOrderedQuestionsWithOrdinalHeader() {
        Long sid = 1L;
        Long taskId = 88L;
        RetrievalScope scope = new RetrievalScope(List.of(), List.of(taskId), true);

        when(jdbcTemplate.query(
                argThat((String sql) -> sql != null && sql.contains("AGAINST")),
                any(RowMapper.class),
                any(Object[].class)))
                .thenReturn(List.of());

        when(jdbcTemplate.query(
                argThat((String sql) -> sql != null && sql.contains("ORDER BY q.id ASC")),
                any(RowMapper.class),
                eq(taskId), eq(sid), anyInt()))
                .thenAnswer(inv -> {
                    RowMapper<Object> mapper = inv.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getLong("id")).thenReturn(701L);
                    when(rs.getString("content")).thenReturn("操作系统采用多道程序设计的主要目的是？");
                    when(rs.getString("answer")).thenReturn("A");
                    when(rs.getString("reference_answer")).thenReturn(null);
                    when(rs.getString("analysis")).thenReturn("提高 CPU 与 I/O 设备利用率");
                    when(rs.getString("set_title")).thenReturn("操作系统第1章习题");
                    return List.of(mapper.mapRow(rs, 0));
                });

        doAnswer(inv -> {
            RowCallbackHandler handler = inv.getArgument(1);
            ResultSet rs = mock(ResultSet.class);
            when(rs.getLong("question_id")).thenReturn(701L);
            when(rs.getString("label")).thenReturn("A");
            when(rs.getString("content")).thenReturn("提高系统资源利用率");
            handler.processRow(rs);
            return null;
        }).when(jdbcTemplate).query(
                argThat((String sql) -> sql != null && sql.contains("FROM question_option")),
                any(RowCallbackHandler.class),
                any(Object.class));

        List<Snippet> snippets = retriever.retrieve(sid, "总结 考点", 10, scope);

        assertEquals(1, snippets.size());
        assertEquals("QUESTION", snippets.get(0).sourceType());
        assertEquals(701L, snippets.get(0).sourceId());
        assertTrue(snippets.get(0).text().contains("【题库：《操作系统第1章习题》 第1题】"));
        assertTrue(snippets.get(0).text().contains("A. 提高系统资源利用率"));
    }

    @Test
    void retrieveScoped_whenFulltextReturnsNoHit_loadsOrderedBlocksFromReferencedResource() {
        Long sid = 1L;
        Long resourceId = 12L;
        RetrievalScope scope = new RetrievalScope(List.of(resourceId), List.of(), true);

        // Stage 1 全文检索零命中
        when(jdbcTemplate.query(
                argThat((String sql) -> sql != null && sql.contains("AGAINST")),
                any(RowMapper.class),
                any(Object[].class)))
                .thenReturn(List.of());

        // Stage 2 兜底加载该讲义有序板块
        when(jdbcTemplate.query(
                argThat((String sql) -> sql != null && sql.contains("ORDER BY b.sort ASC")),
                any(RowMapper.class),
                eq(resourceId), eq(sid), anyInt()))
                .thenAnswer(inv -> {
                    RowMapper<Snippet> mapper = inv.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getLong("id")).thenReturn(501L);
                    when(rs.getLong("resource_id")).thenReturn(resourceId);
                    when(rs.getString("title")).thenReturn("操作系统核心功能");
                    when(rs.getString("summary")).thenReturn("管理处理器、内存、文件与设备");
                    when(rs.getString("key_points_json")).thenReturn("[\"资源管理\",\"用户接口\"]");
                    when(rs.getString("content_markdown")).thenReturn("操作系统向上提供抽象接口，向下管理硬件资源。");
                    when(rs.getString("worked_examples_json")).thenReturn(null);
                    when(rs.getString("examples_json")).thenReturn(null);
                    when(rs.getString("resource_title")).thenReturn("第1章 操作系统概述");
                    return List.of(mapper.mapRow(rs, 0));
                });

        List<Snippet> snippets = retriever.retrieve(sid, "总结 讲义", 10, scope);

        assertEquals(1, snippets.size());
        assertEquals("BLOCK", snippets.get(0).sourceType());
        assertEquals(resourceId, snippets.get(0).resourceId());
        assertTrue(snippets.get(0).text().contains("【讲义：《第1章 操作系统概述》】"));
        assertTrue(snippets.get(0).text().contains("管理处理器、内存、文件与设备"));
    }
}
