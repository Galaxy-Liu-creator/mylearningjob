package com.example.learning.assistant.retrieve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MySQL ngram 全文检索实现：
 * 资源知识板块（标题/摘要/原理解析/要点/例题）、已发布文档切片（content）与题库题目（题干/解析/选项）
 * 三路 UNION，按 MATCH...AGAINST 相关度排序取 TopK，并按学科严格隔离。
 *
 * <p>隔离口径：
 * 1. BLOCK：强制 {@code learning_resource.subject_id = ? AND status = 'PUBLISHED'}。
 * 2. CHUNK：强制 {@code document_import_task.subject_id = ? AND status = 'PUBLISHED'}，
 *    并二次校验关联的学习资源仍处于 PUBLISHED 或关联题库仍存在启用题目（防未审核/驳回/已删资料泄露）。
 * 3. QUESTION：排除明确归属其他学科已发布套题的题目；命中当前学科已发布套题、
 *    当前学科 {@code category.subject_id} 分类树，或唯一无歧义的历史未绑定同名根分类（兼容历史数据）。
 * </p>
 */
@Component
@RequiredArgsConstructor
public class FulltextRetriever implements Retriever {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    static final String CANDIDATE_SQL = """
            (SELECT 'BLOCK' AS source_type,
                    b.id AS source_id,
                    b.resource_id AS resource_id,
                    b.title AS title,
                    MATCH(b.title, b.summary, b.content_markdown, b.key_points_json, b.examples_json, b.worked_examples_json)
                        AGAINST(? IN NATURAL LANGUAGE MODE) AS score
             FROM learning_resource_block b
             JOIN learning_resource r ON r.id = b.resource_id
             WHERE r.subject_id = ?
               AND r.status = 'PUBLISHED'
               AND MATCH(b.title, b.summary, b.content_markdown, b.key_points_json, b.examples_json, b.worked_examples_json)
                   AGAINST(? IN NATURAL LANGUAGE MODE))
            UNION ALL
            (SELECT 'CHUNK' AS source_type,
                    c.id AS source_id,
                    NULL AS resource_id,
                    t.file_name AS title,
                    MATCH(c.content) AGAINST(? IN NATURAL LANGUAGE MODE) AS score
             FROM document_chunk c
             JOIN document_import_task t ON t.id = c.task_id
             WHERE t.subject_id = ?
               AND t.status = 'PUBLISHED'
               AND (
                   (t.import_type = 'LEARNING_RESOURCE'
                    AND EXISTS (
                        SELECT 1 FROM learning_resource r
                        WHERE r.task_id = t.id
                          AND r.subject_id = ?
                          AND r.status = 'PUBLISHED'
                    ))
                   OR
                   (t.import_type = 'QUESTION_BANK'
                    AND t.stored_file_id IS NOT NULL
                    AND EXISTS (
                        SELECT 1 FROM question q
                        WHERE q.source_stored_file_id = t.stored_file_id
                          AND q.status = 1
                    ))
               )
               AND MATCH(c.content) AGAINST(? IN NATURAL LANGUAGE MODE))
            UNION ALL
            (SELECT 'QUESTION' AS source_type,
                    q.id AS source_id,
                    NULL AS resource_id,
                    q.content AS title,
                    q_hit.score AS score
             FROM (
                 SELECT q_id, SUM(part_score) AS score
                 FROM (
                     SELECT q1.id AS q_id,
                            MATCH(q1.content, q1.analysis) AGAINST(? IN NATURAL LANGUAGE MODE) AS part_score
                     FROM question q1
                     WHERE q1.status = 1
                       AND MATCH(q1.content, q1.analysis) AGAINST(? IN NATURAL LANGUAGE MODE)
                     UNION ALL
                     SELECT o.question_id AS q_id,
                            MAX(MATCH(o.content) AGAINST(? IN NATURAL LANGUAGE MODE)) AS part_score
                     FROM question_option o
                     WHERE MATCH(o.content) AGAINST(? IN NATURAL LANGUAGE MODE)
                     GROUP BY o.question_id
                 ) raw_q
                 GROUP BY q_id
             ) q_hit
             JOIN question q ON q.id = q_hit.q_id
             WHERE q.status = 1
               AND NOT EXISTS (
                   SELECT 1
                   FROM document_import_task other_t
                   WHERE other_t.stored_file_id = q.source_stored_file_id
                     AND other_t.import_type = 'QUESTION_BANK'
                     AND other_t.status = 'PUBLISHED'
                     AND other_t.subject_id <> ?
               )
               AND (
                   EXISTS (
                       SELECT 1
                       FROM document_import_task own_t
                       WHERE own_t.subject_id = ?
                         AND own_t.import_type = 'QUESTION_BANK'
                         AND own_t.status = 'PUBLISHED'
                         AND own_t.stored_file_id = q.source_stored_file_id
                   )
                   OR q.category_id IN (
                       SELECT c1.id
                       FROM category c1
                       WHERE c1.subject_id = ?
                       UNION
                       SELECT child.id
                       FROM category child
                       JOIN category parent ON parent.id = child.parent_id
                       WHERE parent.subject_id = ?
                         AND (child.subject_id IS NULL OR child.subject_id = ?)
                   )
                   OR q.category_id IN (
                       SELECT c2.id
                       FROM subject s
                       JOIN category root
                         ON root.parent_id IS NULL
                        AND root.subject_id IS NULL
                        AND root.name = s.name
                       JOIN category c2
                         ON (c2.id = root.id OR c2.parent_id = root.id)
                        AND c2.subject_id IS NULL
                       WHERE s.id = ?
                         AND NOT EXISTS (
                             SELECT 1 FROM category bound
                             WHERE bound.subject_id = s.id
                               AND bound.parent_id IS NULL
                         )
                         AND NOT EXISTS (
                             SELECT 1 FROM subject dup
                             WHERE dup.id <> s.id
                               AND LOWER(TRIM(dup.name)) = LOWER(TRIM(s.name))
                         )
                         AND (
                             SELECT COUNT(*) FROM category dup_root
                             WHERE dup_root.parent_id IS NULL
                               AND dup_root.subject_id IS NULL
                               AND dup_root.name = s.name
                         ) = 1
                   )
               ))
            ORDER BY score DESC
            LIMIT ?
            """;

    /** 单片段喂给 LLM 的最大字符数（保留足够空间呈现精讲正文与选项，同时控制总 token） */
    static final int SNIPPET_MAX_CHARS = 1800;

    /** 来源卡标题最大字符数（题目 content 可能很长） */
    static final int TITLE_MAX_CHARS = 60;

    @Override
    public List<Snippet> retrieve(Long subjectId, String query, int topK) {
        if (subjectId == null || query == null || query.isBlank() || topK <= 0) {
            return List.of();
        }
        List<Candidate> candidates = jdbcTemplate.query(CANDIDATE_SQL,
                (rs, rowNum) -> new Candidate(
                        rs.getString("source_type"),
                        rs.getLong("source_id"),
                        rs.getObject("resource_id") == null ? null : rs.getLong("resource_id"),
                        rs.getString("title"),
                        rs.getDouble("score")),
                query, subjectId, query,
                query, subjectId, subjectId, query,
                query, query, query, query,
                subjectId, subjectId, subjectId, subjectId, subjectId, subjectId,
                topK);
        if (candidates.isEmpty()) {
            return List.of();
        }

        List<Long> blockIds = new ArrayList<>();
        List<Long> chunkIds = new ArrayList<>();
        List<Long> questionIds = new ArrayList<>();
        for (Candidate c : candidates) {
            switch (c.sourceType()) {
                case "BLOCK" -> blockIds.add(c.sourceId());
                case "CHUNK" -> chunkIds.add(c.sourceId());
                case "QUESTION" -> questionIds.add(c.sourceId());
                default -> {
                    // 未知来源类型忽略
                }
            }
        }

        Map<Long, String> blockTexts = blockIds.isEmpty() ? Map.of() : loadBlockTexts(blockIds, query);
        Map<Long, String> chunkTexts = chunkIds.isEmpty() ? Map.of() : loadChunkTexts(chunkIds, query);
        Map<Long, String> questionTexts = questionIds.isEmpty() ? Map.of() : loadQuestionTexts(questionIds, query);

        List<Snippet> result = new ArrayList<>(candidates.size());
        for (Candidate c : candidates) {
            String text = switch (c.sourceType()) {
                case "BLOCK" -> blockTexts.get(c.sourceId());
                case "CHUNK" -> chunkTexts.get(c.sourceId());
                case "QUESTION" -> questionTexts.get(c.sourceId());
                default -> null;
            };
            if (text == null || text.isBlank()) {
                continue;
            }
            result.add(new Snippet(
                    c.sourceType(),
                    c.sourceId(),
                    c.resourceId(),
                    truncate(c.title(), TITLE_MAX_CHARS),
                    text,
                    c.score()));
        }
        return result;
    }

    private Map<Long, String> loadBlockTexts(List<Long> ids, String query) {
        String sql = """
                SELECT id, title, summary, content_markdown, key_points_json, examples_json, worked_examples_json
                FROM learning_resource_block
                WHERE id IN (%s)
                """.formatted(placeholders(ids.size()));
        Map<Long, String> map = new HashMap<>();
        jdbcTemplate.query(sql, rs -> {
            long id = rs.getLong("id");
            String formatted = formatBlockText(
                    rs.getString("title"),
                    rs.getString("summary"),
                    rs.getString("key_points_json"),
                    rs.getString("content_markdown"),
                    rs.getString("worked_examples_json"),
                    rs.getString("examples_json"));
            map.put(id, excerptAroundMatch(formatted, query, SNIPPET_MAX_CHARS, true));
        }, ids.toArray());
        return map;
    }

    private Map<Long, String> loadChunkTexts(List<Long> ids, String query) {
        String sql = "SELECT id, content FROM document_chunk WHERE id IN (%s)".formatted(placeholders(ids.size()));
        Map<Long, String> map = new HashMap<>();
        jdbcTemplate.query(sql, rs -> {
            long id = rs.getLong("id");
            map.put(id, excerptAroundMatch(rs.getString("content"), query, SNIPPET_MAX_CHARS, false));
        }, ids.toArray());
        return map;
    }

    private Map<Long, String> loadQuestionTexts(List<Long> ids, String query) {
        String optionSql = """
                SELECT question_id, label, content
                FROM question_option
                WHERE question_id IN (%s)
                ORDER BY question_id ASC, label ASC
                """.formatted(placeholders(ids.size()));
        Map<Long, List<String>> optionsByQuestion = new HashMap<>();
        jdbcTemplate.query(optionSql, rs -> {
            long qid = rs.getLong("question_id");
            String label = rs.getString("label");
            String content = rs.getString("content");
            optionsByQuestion.computeIfAbsent(qid, k -> new ArrayList<>())
                    .add((label == null ? "" : label.trim()) + ". " + (content == null ? "" : content.trim()));
        }, ids.toArray());

        String questionSql = """
                SELECT id, content, answer, reference_answer, analysis
                FROM question
                WHERE id IN (%s)
                """.formatted(placeholders(ids.size()));
        Map<Long, String> map = new HashMap<>();
        jdbcTemplate.query(questionSql, rs -> {
            long id = rs.getLong("id");
            String formatted = formatQuestionText(
                    rs.getString("content"),
                    optionsByQuestion.getOrDefault(id, List.of()),
                    rs.getString("answer"),
                    rs.getString("reference_answer"),
                    rs.getString("analysis"));
            map.put(id, excerptAroundMatch(formatted, query, SNIPPET_MAX_CHARS, true));
        }, ids.toArray());
        return map;
    }

    String formatBlockText(String title, String summary, String keyPointsJson,
                           String contentMarkdown, String workedExamplesJson, String examplesJson) {
        StringBuilder sb = new StringBuilder();
        if (title != null && !title.isBlank()) {
            sb.append(title.strip());
        }
        if (summary != null && !summary.isBlank()) {
            appendSection(sb, null, summary.strip());
        }
        String keyPoints = formatStringListJson(keyPointsJson);
        if (!keyPoints.isEmpty()) {
            appendSection(sb, "【核心要点】", keyPoints);
        }
        if (contentMarkdown != null && !contentMarkdown.isBlank()) {
            appendSection(sb, "【原理解析】", contentMarkdown.strip());
        }
        String worked = formatWorkedExamplesJson(workedExamplesJson);
        if (!worked.isEmpty()) {
            appendSection(sb, "【典型例题】", worked);
        } else {
            String examples = formatStringListJson(examplesJson);
            if (!examples.isEmpty()) {
                appendSection(sb, "【示例】", examples);
            }
        }
        return sb.toString();
    }

    String formatQuestionText(String content, List<String> options,
                              String answer, String referenceAnswer, String analysis) {
        StringBuilder sb = new StringBuilder();
        if (content != null && !content.isBlank()) {
            sb.append(content.strip());
        }
        if (options != null && !options.isEmpty()) {
            appendSection(sb, "【选项】", String.join("\n", options));
        }
        String effectiveAnswer = firstNonBlank(answer, referenceAnswer);
        appendSection(sb, null, "【答案】" + (effectiveAnswer == null ? "（无）" : effectiveAnswer));
        String effectiveAnalysis = firstNonBlank(analysis, null);
        appendSection(sb, null, "【解析】" + (effectiveAnalysis == null ? "（无）" : effectiveAnalysis));
        return sb.toString();
    }

    private String formatStringListJson(String json) {
        if (json == null || json.isBlank()) {
            return "";
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isArray() || root.isEmpty()) {
                return "";
            }
            List<String> items = new ArrayList<>();
            for (JsonNode node : root) {
                String value = node.isTextual() ? node.asText().strip() : node.toString().strip();
                if (!value.isEmpty()) {
                    items.add("- " + value);
                }
            }
            return String.join("\n", items);
        } catch (Exception ignored) {
            return json.strip();
        }
    }

    private String formatWorkedExamplesJson(String json) {
        if (json == null || json.isBlank()) {
            return "";
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isArray() || root.isEmpty()) {
                return "";
            }
            List<String> parts = new ArrayList<>();
            int idx = 1;
            for (JsonNode node : root) {
                if (!node.isObject()) {
                    continue;
                }
                String exTitle = textField(node, "title");
                String prompt = textField(node, "prompt");
                String solution = textField(node, "solution");
                String answer = textField(node, "answer");
                if (prompt == null && solution == null && answer == null) {
                    continue;
                }
                StringBuilder item = new StringBuilder();
                item.append(idx++).append(". ");
                if (exTitle != null) {
                    item.append(exTitle).append('\n');
                }
                if (prompt != null) {
                    item.append("题目：").append(prompt);
                }
                if (solution != null) {
                    if (item.length() > 0 && item.charAt(item.length() - 1) != '\n') item.append('\n');
                    item.append("思路：").append(solution);
                }
                if (answer != null) {
                    if (item.length() > 0 && item.charAt(item.length() - 1) != '\n') item.append('\n');
                    item.append("答案：").append(answer);
                }
                parts.add(item.toString());
            }
            return String.join("\n", parts);
        } catch (Exception ignored) {
            return json.strip();
        }
    }

    /**
     * 长文本智能摘录：当命中的关键词落在首屏截断位置之后时，保留首行标题（按需）并围绕命中位置开窗，
     * 避免精讲正文或长文档切片的关键段落在头部截断时丢失。
     */
    static String excerptAroundMatch(String text, String query, int maxChars, boolean keepFirstLine) {
        if (text == null) {
            return "";
        }
        String trimmed = text.strip();
        if (trimmed.length() <= maxChars) {
            return trimmed;
        }
        int matchIdx = findFirstKeywordIndex(trimmed, query);
        if (matchIdx < 0 || matchIdx < maxChars - 220) {
            return trimmed.substring(0, maxChars) + "…";
        }

        String prefix = "";
        int contentStartFloor = 0;
        if (keepFirstLine) {
            int newline = trimmed.indexOf('\n');
            if (newline > 0 && newline <= 120) {
                prefix = trimmed.substring(0, newline) + "\n…";
                contentStartFloor = newline + 1;
            } else {
                prefix = "…";
            }
        } else {
            prefix = "…";
        }

        int budget = Math.max(100, maxChars - prefix.length());
        int start = Math.max(contentStartFloor, matchIdx - Math.min(200, budget / 4));
        int end = Math.min(trimmed.length(), start + budget);
        if (end == trimmed.length()) {
            start = Math.max(contentStartFloor, end - budget);
        }
        String body = trimmed.substring(start, end);
        return prefix + body + (end < trimmed.length() ? "…" : "");
    }

    private static int findFirstKeywordIndex(String text, String query) {
        if (query == null || query.isBlank()) {
            return -1;
        }
        String lowerText = text.toLowerCase(Locale.ROOT);
        String[] rawTokens = query.strip().split("[\\s,，。；;、?!？！]+");
        int best = -1;
        for (String token : rawTokens) {
            if (token.length() < 2) {
                continue;
            }
            int idx = lowerText.indexOf(token.toLowerCase(Locale.ROOT));
            if (idx >= 0 && (best < 0 || idx < best)) {
                best = idx;
            }
        }
        if (best >= 0) {
            return best;
        }
        for (String token : rawTokens) {
            if (token.isEmpty()) {
                continue;
            }
            int idx = lowerText.indexOf(token.toLowerCase(Locale.ROOT));
            if (idx >= 0 && (best < 0 || idx < best)) {
                best = idx;
            }
        }
        return best;
    }

    private static void appendSection(StringBuilder sb, String header, String body) {
        if (sb.length() > 0) {
            sb.append('\n');
        }
        if (header != null) {
            sb.append(header).append('\n');
        }
        sb.append(body);
    }

    private static String textField(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asText().strip();
        return text.isEmpty() ? null : text;
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary.strip();
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.strip();
        }
        return null;
    }

    private static String placeholders(int count) {
        return String.join(",", Collections.nCopies(count, "?"));
    }

    private String truncate(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxChars ? text : text.substring(0, maxChars) + "…";
    }

    private record Candidate(
            String sourceType,
            Long sourceId,
            Long resourceId,
            String title,
            double score
    ) {
    }
}
