-- W0.5 DATA-002 改造前后对账：在数据副本或只读会话中执行。
-- 全部输出均为汇总计数，不含 question_id、task_id、user_id 或 file_url，可直接抄录进 update。
-- 本脚本只含事务设置与 SELECT，不得执行 DDL、DML、Flyway clean 或迁移。
--
-- 最低版本要求：MySQL 8.0（使用 CTE）。
--
-- 两个口径的权威来源：
--   旧口径 = 提交 1e295bd 的 StudySetMapper.xml：
--       left join document_import_task t
--              on t.file_url = q.source_file_url
--             and t.import_type = 'QUESTION_BANK'
--             and t.status = 'PUBLISHED'
--       注意它**没有唯一性约束**：一个 file_url 命中多个已发布任务时，join 会放大行数，
--       同一条答题记录/错题会被计入多个套题分组——这是旧口径的重复计数缺陷。
--   新口径 = 当前 StudySetMapper.xml 的 uniquePublishedQuestionBankTaskJoin：
--       concat('sid:'|'url:', ...) 两分支 union all -> group by source_key having count(*) = 1
--       -> 与 question 的 CASE 键 join。source_key 唯一，故每道题至多匹配一行。
--   mapper 变更时本脚本必须同步，否则对账口径失效。
--
-- 口径说明：mapper 的查询按 user_id 过滤，本脚本做的是**全库总量**对账，
-- 用于回答「有没有漏算或重复计数」；单用户视图差异需另行抽样验证。

-- SET SESSION 不可省略：裸 `SET TRANSACTION READ ONLY` 只作用于下一个事务，
-- 且不会改变 @@session.transaction_read_only，下面的自检会恒读到 0。
SET SESSION TRANSACTION READ ONLY;
START TRANSACTION READ ONLY;

SELECT DATABASE() AS database_name,
       @@session.transaction_read_only AS session_read_only,
       @@global.read_only AS global_read_only,
       VERSION() AS server_version,
       NOW(6) AS started_at;

-- ---------------------------------------------------------------------------
-- 1. 题目层：新旧匹配状态交叉表【核心对账输出】
--
-- 读法：
--   LEGACY_UNGROUPED      x CURRENT_GROUPED    改造修好的：旧口径匹配不上、新口径正常分组
--   LEGACY_GROUPED_UNIQUE x CURRENT_GROUPED    两口径都分组（归属是否相同见第 2 段）
--   LEGACY_GROUPED_UNIQUE x CURRENT_UNGROUPED  ★ 退化为散题，需业务逐类确认是否可接受
--   LEGACY_DUPLICATED     x 任意               旧口径重复计数的 population；
--                                              新口径按设计归散题，属修复而非退化
--   LEGACY_UNGROUPED      x CURRENT_UNGROUPED  两口径都是散题，非变更项
-- ---------------------------------------------------------------------------
WITH unique_published_source AS (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
),
question_match AS (
    SELECT q.id AS question_id,
           (SELECT COUNT(*)
            FROM document_import_task t
            WHERE t.file_url = q.source_file_url
              AND t.import_type = 'QUESTION_BANK'
              AND t.status = 'PUBLISHED') AS legacy_match_count,
           s.task_id AS current_task_id
    FROM question q
    LEFT JOIN unique_published_source s
           ON s.source_key = CASE
                                 WHEN q.source_stored_file_id IS NOT NULL
                                     THEN CONCAT('sid:', q.source_stored_file_id)
                                 WHEN q.source_file_url IS NOT NULL
                                     THEN CONCAT('url:', q.source_file_url)
                             END
)
SELECT CASE
           WHEN legacy_match_count = 0 THEN 'LEGACY_UNGROUPED'
           WHEN legacy_match_count = 1 THEN 'LEGACY_GROUPED_UNIQUE'
           ELSE 'LEGACY_DUPLICATED'
       END AS legacy_state,
       CASE
           WHEN current_task_id IS NULL THEN 'CURRENT_UNGROUPED'
           ELSE 'CURRENT_GROUPED'
       END AS current_state,
       COUNT(*) AS question_count
FROM question_match
GROUP BY legacy_state, current_state
ORDER BY legacy_state, current_state;

-- ---------------------------------------------------------------------------
-- 2. 归属变化：两口径都分组，但归到了不同的套题。
--    非零时必须逐类由业务确认；本段只输出数量，不输出任何 ID。
-- ---------------------------------------------------------------------------
WITH unique_published_source AS (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
)
SELECT 'GROUPED_BOTH_SAME_TASK' AS check_name, COUNT(*) AS question_count
FROM question q
JOIN unique_published_source s
     ON s.source_key = CASE
                           WHEN q.source_stored_file_id IS NOT NULL
                               THEN CONCAT('sid:', q.source_stored_file_id)
                           WHEN q.source_file_url IS NOT NULL
                               THEN CONCAT('url:', q.source_file_url)
                       END
JOIN document_import_task lt
     ON lt.file_url = q.source_file_url
    AND lt.import_type = 'QUESTION_BANK'
    AND lt.status = 'PUBLISHED'
WHERE (SELECT COUNT(*)
       FROM document_import_task t
       WHERE t.file_url = q.source_file_url
         AND t.import_type = 'QUESTION_BANK'
         AND t.status = 'PUBLISHED') = 1
  AND lt.id = s.task_id
UNION ALL
SELECT 'GROUPED_BOTH_DIFFERENT_TASK', COUNT(*)
FROM question q
JOIN (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
) s
     ON s.source_key = CASE
                           WHEN q.source_stored_file_id IS NOT NULL
                               THEN CONCAT('sid:', q.source_stored_file_id)
                           WHEN q.source_file_url IS NOT NULL
                               THEN CONCAT('url:', q.source_file_url)
                       END
JOIN document_import_task lt
     ON lt.file_url = q.source_file_url
    AND lt.import_type = 'QUESTION_BANK'
    AND lt.status = 'PUBLISHED'
WHERE (SELECT COUNT(*)
       FROM document_import_task t
       WHERE t.file_url = q.source_file_url
         AND t.import_type = 'QUESTION_BANK'
         AND t.status = 'PUBLISHED') = 1
  AND lt.id <> s.task_id;

-- ---------------------------------------------------------------------------
-- 3. 重复计数不变量：新口径下每道题至多匹配一个套题。
--    duplicated_questions 必须为 0。非 0 说明派生表的 source_key 不唯一，
--    即 having count(*) = 1 的去歧义失效，须立即停止并排查 mapper。
-- ---------------------------------------------------------------------------
WITH unique_published_source AS (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
)
SELECT 'CURRENT_DUPLICATED_QUESTIONS' AS check_name, COUNT(*) AS duplicated_questions
FROM (
    SELECT q.id
    FROM question q
    JOIN unique_published_source s
         ON s.source_key = CASE
                               WHEN q.source_stored_file_id IS NOT NULL
                                   THEN CONCAT('sid:', q.source_stored_file_id)
                               WHEN q.source_file_url IS NOT NULL
                                   THEN CONCAT('url:', q.source_file_url)
                           END
    GROUP BY q.id
    HAVING COUNT(*) > 1
) duplicated;

-- ---------------------------------------------------------------------------
-- 4. 套题数（distinct 分组数）新旧对比。
--    旧口径统计所有被至少一道题命中的已发布任务；新口径统计派生表中被命中的唯一来源。
-- ---------------------------------------------------------------------------
SELECT 'LEGACY_DISTINCT_TASK_GROUPS' AS check_name, COUNT(DISTINCT t.id) AS task_groups
FROM question q
JOIN document_import_task t
     ON t.file_url = q.source_file_url
    AND t.import_type = 'QUESTION_BANK'
    AND t.status = 'PUBLISHED'
UNION ALL
SELECT 'CURRENT_DISTINCT_TASK_GROUPS', COUNT(DISTINCT s.task_id)
FROM question q
JOIN (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
) s
     ON s.source_key = CASE
                           WHEN q.source_stored_file_id IS NOT NULL
                               THEN CONCAT('sid:', q.source_stored_file_id)
                           WHEN q.source_file_url IS NOT NULL
                               THEN CONCAT('url:', q.source_file_url)
                       END;

-- ---------------------------------------------------------------------------
-- 5. 答题记录：行数放大检测与成组/散题归属。
--
-- 不变量：
--   ANSWER_RECORD_JOINED_TO_QUESTION = ANSWER_RECORD_CURRENT_JOINED_ROWS
--       新口径不得放大行数。不相等即为重复计数。
--   ANSWER_RECORD_LEGACY_JOINED_ROWS > ANSWER_RECORD_JOINED_TO_QUESTION
--       说明旧口径确实存在重复计数，差值即被重复统计的记录数。
--   ANSWER_RECORD_BASE_ROWS - ANSWER_RECORD_JOINED_TO_QUESTION
--       = 题目已不存在的孤儿答题记录（两个口径都会丢弃，非本次变更引入）。
-- ---------------------------------------------------------------------------
SELECT 'ANSWER_RECORD_BASE_ROWS' AS check_name, COUNT(*) AS row_count
FROM answer_record
UNION ALL
SELECT 'ANSWER_RECORD_JOINED_TO_QUESTION', COUNT(*)
FROM answer_record ar
JOIN question q ON q.id = ar.question_id
UNION ALL
SELECT 'ANSWER_RECORD_LEGACY_JOINED_ROWS', COUNT(*)
FROM answer_record ar
JOIN question q ON q.id = ar.question_id
LEFT JOIN document_import_task t
       ON t.file_url = q.source_file_url
      AND t.import_type = 'QUESTION_BANK'
      AND t.status = 'PUBLISHED'
UNION ALL
SELECT 'ANSWER_RECORD_LEGACY_GROUPED_ROWS', COUNT(*)
FROM answer_record ar
JOIN question q ON q.id = ar.question_id
JOIN document_import_task t
     ON t.file_url = q.source_file_url
    AND t.import_type = 'QUESTION_BANK'
    AND t.status = 'PUBLISHED'
UNION ALL
SELECT 'ANSWER_RECORD_CURRENT_JOINED_ROWS', COUNT(*)
FROM answer_record ar
JOIN question q ON q.id = ar.question_id
LEFT JOIN (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
) s ON s.source_key = CASE
                          WHEN q.source_stored_file_id IS NOT NULL
                              THEN CONCAT('sid:', q.source_stored_file_id)
                          WHEN q.source_file_url IS NOT NULL
                              THEN CONCAT('url:', q.source_file_url)
                      END
UNION ALL
SELECT 'ANSWER_RECORD_CURRENT_GROUPED_ROWS', COUNT(*)
FROM answer_record ar
JOIN question q ON q.id = ar.question_id
JOIN (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
) s ON s.source_key = CASE
                          WHEN q.source_stored_file_id IS NOT NULL
                              THEN CONCAT('sid:', q.source_stored_file_id)
                          WHEN q.source_file_url IS NOT NULL
                              THEN CONCAT('url:', q.source_file_url)
                      END;

-- ---------------------------------------------------------------------------
-- 6. 错题：与第 5 段同构的行数放大检测与归属对比。
-- ---------------------------------------------------------------------------
SELECT 'WRONG_QUESTION_BASE_ROWS' AS check_name, COUNT(*) AS row_count
FROM wrong_question
UNION ALL
SELECT 'WRONG_QUESTION_JOINED_TO_QUESTION', COUNT(*)
FROM wrong_question w
JOIN question q ON q.id = w.question_id
UNION ALL
SELECT 'WRONG_QUESTION_LEGACY_JOINED_ROWS', COUNT(*)
FROM wrong_question w
JOIN question q ON q.id = w.question_id
LEFT JOIN document_import_task t
       ON t.file_url = q.source_file_url
      AND t.import_type = 'QUESTION_BANK'
      AND t.status = 'PUBLISHED'
UNION ALL
SELECT 'WRONG_QUESTION_LEGACY_GROUPED_ROWS', COUNT(*)
FROM wrong_question w
JOIN question q ON q.id = w.question_id
JOIN document_import_task t
     ON t.file_url = q.source_file_url
    AND t.import_type = 'QUESTION_BANK'
    AND t.status = 'PUBLISHED'
UNION ALL
SELECT 'WRONG_QUESTION_CURRENT_JOINED_ROWS', COUNT(*)
FROM wrong_question w
JOIN question q ON q.id = w.question_id
LEFT JOIN (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
) s ON s.source_key = CASE
                          WHEN q.source_stored_file_id IS NOT NULL
                              THEN CONCAT('sid:', q.source_stored_file_id)
                          WHEN q.source_file_url IS NOT NULL
                              THEN CONCAT('url:', q.source_file_url)
                      END
UNION ALL
SELECT 'WRONG_QUESTION_CURRENT_GROUPED_ROWS', COUNT(*)
FROM wrong_question w
JOIN question q ON q.id = w.question_id
JOIN (
    SELECT source_key, MIN(id) AS task_id
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url), id
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
) s ON s.source_key = CASE
                          WHEN q.source_stored_file_id IS NOT NULL
                              THEN CONCAT('sid:', q.source_stored_file_id)
                          WHEN q.source_file_url IS NOT NULL
                              THEN CONCAT('url:', q.source_file_url)
                      END;

ROLLBACK;
