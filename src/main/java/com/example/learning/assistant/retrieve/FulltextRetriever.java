package com.example.learning.assistant.retrieve;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * MySQL ngram 全文检索实现：
 * 资源知识板块（title+summary）、导入文档切片（content）与题库题目（content+analysis）
 * 三路 UNION，按 MATCH...AGAINST 相关度排序取 TopK，学科间语料隔离。
 * 题目按「学科名 = 顶级分类名」解析所属分类集合（与练习/学习记录的学科口径一致）。
 */
@Component
@RequiredArgsConstructor
public class FulltextRetriever implements Retriever {

    private final JdbcTemplate jdbcTemplate;

    private static final String SQL = """
            (SELECT 'BLOCK' AS source_type,
                    b.id AS source_id,
                    b.resource_id AS resource_id,
                    b.title AS title,
                    CONCAT(b.title, '\n', COALESCE(b.summary, ''), '\n', COALESCE(b.key_points_json, '')) AS text,
                    MATCH(b.title, b.summary) AGAINST(? IN NATURAL LANGUAGE MODE) AS score
             FROM learning_resource_block b
             JOIN learning_resource r ON r.id = b.resource_id
             WHERE r.subject_id = ? AND r.status = 'PUBLISHED'
               AND MATCH(b.title, b.summary) AGAINST(? IN NATURAL LANGUAGE MODE))
            UNION ALL
            (SELECT 'CHUNK' AS source_type,
                    c.id AS source_id,
                    NULL AS resource_id,
                    t.file_name AS title,
                    c.content AS text,
                    MATCH(c.content) AGAINST(? IN NATURAL LANGUAGE MODE) AS score
             FROM document_chunk c
             JOIN document_import_task t ON t.id = c.task_id
             WHERE t.subject_id = ?
               AND MATCH(c.content) AGAINST(? IN NATURAL LANGUAGE MODE))
            UNION ALL
            (SELECT 'QUESTION' AS source_type,
                    q.id AS source_id,
                    NULL AS resource_id,
                    q.content AS title,
                    CONCAT_WS('\n', q.content,
                              CONCAT('【答案】', COALESCE(q.answer, q.reference_answer, '（无）')),
                              CONCAT('【解析】', COALESCE(q.analysis, '（无）'))) AS text,
                    MATCH(q.content, q.analysis) AGAINST(? IN NATURAL LANGUAGE MODE) AS score
             FROM question q
             WHERE q.status = 1
               AND MATCH(q.content, q.analysis) AGAINST(? IN NATURAL LANGUAGE MODE)
               AND q.category_id IN (
                   SELECT c2.id
                   FROM subject s
                   JOIN category root ON root.parent_id IS NULL AND root.name = s.name
                   JOIN category c2 ON c2.id = root.id OR c2.parent_id = root.id
                   WHERE s.id = ?))
            ORDER BY score DESC
            LIMIT ?
            """;

    /** 单片段喂给 LLM 的最大字符数（切片可能很长，截断防 token 爆炸） */
    private static final int SNIPPET_MAX_CHARS = 1200;

    /** 来源卡标题最大字符数（题目 content 可能很长） */
    private static final int TITLE_MAX_CHARS = 60;

    @Override
    public List<Snippet> retrieve(Long subjectId, String query, int topK) {
        return jdbcTemplate.query(SQL,
                (rs, rowNum) -> new Snippet(
                        rs.getString("source_type"),
                        rs.getLong("source_id"),
                        rs.getObject("resource_id") == null ? null : rs.getLong("resource_id"),
                        truncate(rs.getString("title"), TITLE_MAX_CHARS),
                        truncate(rs.getString("text"), SNIPPET_MAX_CHARS),
                        rs.getDouble("score")),
                query, subjectId, query,
                query, subjectId, query,
                query, query, subjectId,
                topK);
    }

    private String truncate(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxChars ? text : text.substring(0, maxChars) + "…";
    }
}
