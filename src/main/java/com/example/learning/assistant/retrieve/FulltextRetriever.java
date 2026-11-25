package com.example.learning.assistant.retrieve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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

    @Override
    public List<Snippet> retrieve(Long subjectId, String query, int topK, RetrievalScope scope) {
        if (scope == null || !scope.isScoped()) {
            return retrieve(subjectId, query, topK);
        }
        if (subjectId == null || topK <= 0) {
            return List.of();
        }

        List<ScopedSnippet> stage1 = (query == null || query.isBlank())
                ? List.of()
                : queryScopedFulltext(subjectId, query, topK, scope);

        List<TargetRef> orderedTargets = new ArrayList<>();
        for (Long rid : scope.resourceIds()) {
            orderedTargets.add(new TargetRef(TargetKind.RESOURCE, rid));
        }
        for (Long tid : scope.questionSetTaskIds()) {
            orderedTargets.add(new TargetRef(TargetKind.QUESTION_SET, tid));
        }

        Map<String, Integer> hitCountByTarget = new HashMap<>();
        Set<String> seenSnippets = new HashSet<>();
        List<ScopedSnippet> selected = new ArrayList<>();
        for (ScopedSnippet item : stage1) {
            String key = snippetKey(item.snippet().sourceType(), item.snippet().sourceId());
            if (!seenSnippets.add(key)) {
                continue;
            }
            selected.add(item);
            hitCountByTarget.merge(item.targetKey(), 1, Integer::sum);
        }

        List<TargetRef> missingTargets = orderedTargets.stream()
                .filter(t -> hitCountByTarget.getOrDefault(t.key(), 0) == 0)
                .toList();

        // 若多个引用中部分目标零命中且已占满 topK，则从多命中目标尾部让出至少 1 个名额，避免指定资料完全缺席
        if (!missingTargets.isEmpty() && selected.size() + missingTargets.size() > topK) {
            int needToFree = selected.size() + missingTargets.size() - topK;
            for (int i = selected.size() - 1; i >= 0 && needToFree > 0; i--) {
                String tKey = selected.get(i).targetKey();
                if (hitCountByTarget.getOrDefault(tKey, 0) > 1) {
                    ScopedSnippet removed = selected.remove(i);
                    seenSnippets.remove(snippetKey(removed.snippet().sourceType(), removed.snippet().sourceId()));
                    hitCountByTarget.merge(tKey, -1, Integer::sum);
                    needToFree--;
                }
            }
        }

        // 先为全文零命中的显式引用目标补充有序内容
        int remaining = topK - selected.size();
        if (remaining > 0 && !missingTargets.isEmpty()) {
            fillOrderedCoverage(subjectId, missingTargets, remaining, query, seenSnippets, selected, hitCountByTarget);
        }

        // 宽泛总结/梳理/出题提问时，若有余量，为显式引用的全部目标继续补充有序内容，避免仅凭单关键词遗漏主体
        remaining = topK - selected.size();
        if (remaining > 0 && scope.preferBroadCoverage()) {
            fillOrderedCoverage(subjectId, orderedTargets, remaining, query, seenSnippets, selected, hitCountByTarget);
        }

        return selected.stream().map(ScopedSnippet::snippet).toList();
    }

    static String buildScopedCandidateSql(RetrievalScope scope) {
        List<String> branches = new ArrayList<>();
        if (scope.hasResources()) {
            String resPh = placeholders(scope.resourceIds().size());
            branches.add("""
                    (SELECT 'BLOCK' AS source_type,
                            b.id AS source_id,
                            b.resource_id AS resource_id,
                            r.id AS owner_id,
                            r.title AS owner_title,
                            b.title AS title,
                            MATCH(b.title, b.summary, b.content_markdown, b.key_points_json, b.examples_json, b.worked_examples_json)
                                AGAINST(? IN NATURAL LANGUAGE MODE) AS score
                     FROM learning_resource_block b
                     JOIN learning_resource r ON r.id = b.resource_id
                     WHERE r.subject_id = ?
                       AND r.status = 'PUBLISHED'
                       AND r.id IN (%s)
                       AND MATCH(b.title, b.summary, b.content_markdown, b.key_points_json, b.examples_json, b.worked_examples_json)
                           AGAINST(? IN NATURAL LANGUAGE MODE))
                    """.formatted(resPh));
            branches.add("""
                    (SELECT 'CHUNK' AS source_type,
                            c.id AS source_id,
                            NULL AS resource_id,
                            r.id AS owner_id,
                            r.title AS owner_title,
                            r.title AS title,
                            MATCH(c.content) AGAINST(? IN NATURAL LANGUAGE MODE) AS score
                     FROM document_chunk c
                     JOIN document_import_task t ON t.id = c.task_id
                     JOIN learning_resource r ON r.task_id = t.id
                     WHERE t.subject_id = ?
                       AND t.status = 'PUBLISHED'
                       AND t.import_type = 'LEARNING_RESOURCE'
                       AND r.subject_id = ?
                       AND r.status = 'PUBLISHED'
                       AND r.id IN (%s)
                       AND NOT EXISTS (
                           SELECT 1 FROM learning_resource_block lb WHERE lb.resource_id = r.id
                       )
                       AND MATCH(c.content) AGAINST(? IN NATURAL LANGUAGE MODE))
                    """.formatted(resPh));
        }
        if (scope.hasQuestionSets()) {
            String setPh = placeholders(scope.questionSetTaskIds().size());
            branches.add("""
                    (SELECT 'QUESTION' AS source_type,
                            q.id AS source_id,
                            NULL AS resource_id,
                            t.id AS owner_id,
                            t.file_name AS owner_title,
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
                     JOIN document_import_task t
                       ON t.stored_file_id = q.source_stored_file_id
                      AND t.subject_id = ?
                      AND t.import_type = 'QUESTION_BANK'
                      AND t.status = 'PUBLISHED'
                      AND t.stored_file_id IS NOT NULL
                      AND t.id IN (%s)
                     WHERE q.status = 1)
                    """.formatted(setPh));
        }
        return String.join("\nUNION ALL\n", branches) + "\nORDER BY score DESC\nLIMIT ?";
    }

    private List<ScopedSnippet> queryScopedFulltext(Long subjectId, String query, int topK, RetrievalScope scope) {
        String sql = buildScopedCandidateSql(scope);
        List<Object> args = new ArrayList<>();
        if (scope.hasResources()) {
            // BLOCK 分支
            args.add(query);
            args.add(subjectId);
            args.addAll(scope.resourceIds());
            args.add(query);
            // CHUNK 分支（无板块讲义兜底）
            args.add(query);
            args.add(subjectId);
            args.add(subjectId);
            args.addAll(scope.resourceIds());
            args.add(query);
        }
        if (scope.hasQuestionSets()) {
            args.add(query);
            args.add(query);
            args.add(query);
            args.add(query);
            args.add(subjectId);
            args.addAll(scope.questionSetTaskIds());
        }
        args.add(topK);

        List<ScopedCandidate> candidates = jdbcTemplate.query(sql,
                (rs, rowNum) -> new ScopedCandidate(
                        rs.getString("source_type"),
                        rs.getLong("source_id"),
                        rs.getObject("resource_id") == null ? null : rs.getLong("resource_id"),
                        rs.getLong("owner_id"),
                        rs.getString("owner_title"),
                        rs.getString("title"),
                        rs.getDouble("score")),
                args.toArray());
        if (candidates.isEmpty()) {
            return List.of();
        }

        List<Long> blockIds = new ArrayList<>();
        List<Long> chunkIds = new ArrayList<>();
        List<Long> questionIds = new ArrayList<>();
        for (ScopedCandidate c : candidates) {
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

        List<ScopedSnippet> result = new ArrayList<>(candidates.size());
        for (ScopedCandidate c : candidates) {
            String rawText = switch (c.sourceType()) {
                case "BLOCK" -> blockTexts.get(c.sourceId());
                case "CHUNK" -> chunkTexts.get(c.sourceId());
                case "QUESTION" -> questionTexts.get(c.sourceId());
                default -> null;
            };
            if (rawText == null || rawText.isBlank()) {
                continue;
            }
            String prefix = "QUESTION".equals(c.sourceType())
                    ? formatQuestionSetHeader(c.ownerTitle(), null)
                    : formatResourceHeader(c.ownerTitle());
            String tKey = "QUESTION".equals(c.sourceType())
                    ? TargetRef.keyOf(TargetKind.QUESTION_SET, c.ownerId())
                    : TargetRef.keyOf(TargetKind.RESOURCE, c.ownerId());
            Snippet snippet = new Snippet(
                    c.sourceType(),
                    c.sourceId(),
                    c.resourceId(),
                    truncate(c.title(), TITLE_MAX_CHARS),
                    prefix + rawText,
                    c.score());
            result.add(new ScopedSnippet(tKey, snippet));
        }
        return result;
    }

    /** 轮询为指定目标补充有序片段（每轮每个目标最多补 1 条，直到用完预算或耗尽候选），确保多目标均衡覆盖。 */
    private void fillOrderedCoverage(Long subjectId,
                                     List<TargetRef> targets,
                                     int budget,
                                     String query,
                                     Set<String> seenSnippets,
                                     List<ScopedSnippet> selected,
                                     Map<String, Integer> hitCountByTarget) {
        if (budget <= 0 || targets.isEmpty()) {
            return;
        }
        int fetchLimit = Math.min(budget + 4, 12);
        Map<String, List<Snippet>> pools = new LinkedHashMap<>();
        for (TargetRef target : targets) {
            List<Snippet> loaded = target.kind() == TargetKind.RESOURCE
                    ? loadOrderedResourceSnippets(subjectId, target.id(), fetchLimit, query)
                    : loadOrderedQuestionSetSnippets(subjectId, target.id(), fetchLimit, query);
            List<Snippet> fresh = new ArrayList<>();
            for (Snippet s : loaded) {
                if (!seenSnippets.contains(snippetKey(s.sourceType(), s.sourceId()))) {
                    fresh.add(s);
                }
            }
            if (!fresh.isEmpty()) {
                pools.put(target.key(), fresh);
            }
        }

        int added = 0;
        int cursor = 0;
        while (added < budget && !pools.isEmpty()) {
            boolean progressed = false;
            for (Map.Entry<String, List<Snippet>> entry : pools.entrySet()) {
                if (added >= budget) {
                    break;
                }
                List<Snippet> list = entry.getValue();
                if (cursor < list.size()) {
                    Snippet s = list.get(cursor);
                    if (seenSnippets.add(snippetKey(s.sourceType(), s.sourceId()))) {
                        selected.add(new ScopedSnippet(entry.getKey(), s));
                        hitCountByTarget.merge(entry.getKey(), 1, Integer::sum);
                        added++;
                        progressed = true;
                    }
                }
            }
            if (!progressed) {
                break;
            }
            cursor++;
        }
    }

    private List<Snippet> loadOrderedResourceSnippets(Long subjectId, Long resourceId, int limit, String query) {
        String blockSql = """
                SELECT b.id, b.resource_id, b.title, b.summary, b.content_markdown,
                       b.key_points_json, b.examples_json, b.worked_examples_json,
                       r.title AS resource_title
                FROM learning_resource_block b
                JOIN learning_resource r ON r.id = b.resource_id
                WHERE r.id = ?
                  AND r.subject_id = ?
                  AND r.status = 'PUBLISHED'
                ORDER BY b.sort ASC, b.id ASC
                LIMIT ?
                """;
        List<Snippet> snippets = jdbcTemplate.query(blockSql, (rs, rowNum) -> {
            String formatted = formatBlockText(
                    rs.getString("title"),
                    rs.getString("summary"),
                    rs.getString("key_points_json"),
                    rs.getString("content_markdown"),
                    rs.getString("worked_examples_json"),
                    rs.getString("examples_json"));
            String excerpt = excerptAroundMatch(formatted, query, SNIPPET_MAX_CHARS, true);
            String text = formatResourceHeader(rs.getString("resource_title")) + excerpt;
            return new Snippet(
                    "BLOCK",
                    rs.getLong("id"),
                    rs.getLong("resource_id"),
                    truncate(rs.getString("title"), TITLE_MAX_CHARS),
                    text,
                    0.0);
        }, resourceId, subjectId, limit);

        if (!snippets.isEmpty()) {
            return snippets;
        }

        // 无结构化板块的讲义退回其已发布原始切片
        String chunkSql = """
                SELECT c.id, c.content, r.title AS resource_title
                FROM document_chunk c
                JOIN document_import_task t ON t.id = c.task_id
                JOIN learning_resource r ON r.task_id = t.id
                WHERE r.id = ?
                  AND r.subject_id = ?
                  AND r.status = 'PUBLISHED'
                  AND t.subject_id = ?
                  AND t.status = 'PUBLISHED'
                  AND t.import_type = 'LEARNING_RESOURCE'
                ORDER BY c.chunk_index ASC, c.id ASC
                LIMIT ?
                """;
        return jdbcTemplate.query(chunkSql, (rs, rowNum) -> {
            String excerpt = excerptAroundMatch(rs.getString("content"), query, SNIPPET_MAX_CHARS, false);
            String resourceTitle = rs.getString("resource_title");
            String text = formatResourceHeader(resourceTitle) + excerpt;
            return new Snippet(
                    "CHUNK",
                    rs.getLong("id"),
                    null,
                    truncate(resourceTitle, TITLE_MAX_CHARS),
                    text,
                    0.0);
        }, resourceId, subjectId, subjectId, limit);
    }

    private List<Snippet> loadOrderedQuestionSetSnippets(Long subjectId, Long taskId, int limit, String query) {
        String sql = """
                SELECT q.id, q.content, q.answer, q.reference_answer, q.analysis,
                       t.file_name AS set_title
                FROM question q
                JOIN document_import_task t ON t.stored_file_id = q.source_stored_file_id
                WHERE t.id = ?
                  AND t.subject_id = ?
                  AND t.import_type = 'QUESTION_BANK'
                  AND t.status = 'PUBLISHED'
                  AND t.stored_file_id IS NOT NULL
                  AND q.status = 1
                ORDER BY q.id ASC
                LIMIT ?
                """;
        List<OrderedQuestionRow> rows = jdbcTemplate.query(sql, (rs, rowNum) -> new OrderedQuestionRow(
                rs.getLong("id"),
                rs.getString("content"),
                rs.getString("answer"),
                rs.getString("reference_answer"),
                rs.getString("analysis"),
                rs.getString("set_title")), taskId, subjectId, limit);
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> qIds = rows.stream().map(OrderedQuestionRow::id).toList();
        Map<Long, List<String>> optionsByQuestion = loadOptionsByQuestionIds(qIds);

        List<Snippet> snippets = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            OrderedQuestionRow row = rows.get(i);
            String formatted = formatQuestionText(
                    row.content(),
                    optionsByQuestion.getOrDefault(row.id(), List.of()),
                    row.answer(),
                    row.referenceAnswer(),
                    row.analysis());
            String excerpt = excerptAroundMatch(formatted, query, SNIPPET_MAX_CHARS, true);
            String text = formatQuestionSetHeader(row.setTitle(), i + 1) + excerpt;
            snippets.add(new Snippet(
                    "QUESTION",
                    row.id(),
                    null,
                    truncate(row.content(), TITLE_MAX_CHARS),
                    text,
                    0.0));
        }
        return snippets;
    }

    private Map<Long, List<String>> loadOptionsByQuestionIds(List<Long> ids) {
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
        return optionsByQuestion;
    }

    private static String formatResourceHeader(String resourceTitle) {
        if (resourceTitle == null || resourceTitle.isBlank()) {
            return "";
        }
        return "【讲义：《" + resourceTitle.strip() + "》】\n";
    }

    private static String formatQuestionSetHeader(String setTitle, Integer ordinal) {
        if (setTitle == null || setTitle.isBlank()) {
            return ordinal == null ? "" : "【第" + ordinal + "题】\n";
        }
        if (ordinal == null) {
            return "【题库：《" + setTitle.strip() + "》】\n";
        }
        return "【题库：《" + setTitle.strip() + "》 第" + ordinal + "题】\n";
    }

    private static String snippetKey(String sourceType, Long sourceId) {
        return sourceType + ":" + sourceId;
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
        Map<Long, List<String>> optionsByQuestion = loadOptionsByQuestionIds(ids);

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

    private record ScopedCandidate(
            String sourceType,
            Long sourceId,
            Long resourceId,
            Long ownerId,
            String ownerTitle,
            String title,
            double score
    ) {
    }

    private record ScopedSnippet(
            String targetKey,
            Snippet snippet
    ) {
    }

    private enum TargetKind {
        RESOURCE,
        QUESTION_SET
    }

    private record TargetRef(TargetKind kind, Long id) {
        String key() {
            return keyOf(kind, id);
        }

        static String keyOf(TargetKind kind, Long id) {
            return (kind == TargetKind.RESOURCE ? "R:" : "Q:") + id;
        }
    }

    private record OrderedQuestionRow(
            Long id,
            String content,
            String answer,
            String referenceAnswer,
            String analysis,
            String setTitle
    ) {
    }
}
