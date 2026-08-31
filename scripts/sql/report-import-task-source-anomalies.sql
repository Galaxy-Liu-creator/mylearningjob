-- W0.5 DATA-002 只读对账：在数据副本或生产只读会话中执行。
-- 输出仅用于人工映射；不要把结果或真实来源 URL 提交到仓库。
--
-- 分类含义（与 mapper/StudySetMapper.xml 的关联规则一一对应）：
--   OK_STORED_FILE          经 stored_file_id 唯一匹配已发布任务，正常分组。
--   LEGACY_URL_MATCHED      V11 之前的历史题目，当前由 file_url 兼容分支撑着分组。
--                           ★ 这是 V15 门禁要归零的population：它归零前 file_url 仍是活跃读取方，
--                             兼容分支不能删除，V15 也不能执行。
--   LEGACY_URL_ORPHAN       只有历史 URL 且匹配不到任何已发布任务；改造前后都是散题，非退化项。
--   LEGACY_URL_AMBIGUOUS    同一历史 URL 对应多个已发布任务，归散题以免重复计数。
--   NO_PUBLISHED_TASK       有 stored_file_id 但没有已发布任务。
--   MULTIPLE_PUBLISHED_TASKS 一个 stored_file 对应多个已发布任务，归散题以免重复计数。
--   NO_SOURCE               既无 stored_file_id 也无 source_file_url，本就是散题。

-- ---------------------------------------------------------------------------
-- 1. 汇总（不含任何 URL/ID 明细，可直接抄录进复查快照）
-- ---------------------------------------------------------------------------
SELECT classification,
       COUNT(*) AS question_count
FROM (
    SELECT CASE
               WHEN q.source_stored_file_id IS NOT NULL THEN
                   CASE (SELECT COUNT(*)
                         FROM document_import_task t
                         WHERE t.stored_file_id = q.source_stored_file_id
                           AND t.import_type = 'QUESTION_BANK'
                           AND t.status = 'PUBLISHED')
                       WHEN 0 THEN 'NO_PUBLISHED_TASK'
                       WHEN 1 THEN 'OK_STORED_FILE'
                       ELSE 'MULTIPLE_PUBLISHED_TASKS'
                   END
               WHEN q.source_file_url IS NOT NULL THEN
                   CASE (SELECT COUNT(*)
                         FROM document_import_task t
                         WHERE t.stored_file_id IS NULL
                           AND t.file_url = q.source_file_url
                           AND t.import_type = 'QUESTION_BANK'
                           AND t.status = 'PUBLISHED')
                       WHEN 0 THEN 'LEGACY_URL_ORPHAN'
                       WHEN 1 THEN 'LEGACY_URL_MATCHED'
                       ELSE 'LEGACY_URL_AMBIGUOUS'
                   END
               ELSE 'NO_SOURCE'
           END AS classification
    FROM question q
) classified
GROUP BY classification
ORDER BY question_count DESC;

-- ---------------------------------------------------------------------------
-- 2. V15 门禁判定：兼容分支承载量必须为 0
--    非 0 表示 document_import_task.file_url 仍被 StudySetMapper 实际读取，
--    "运行调用统计为零" 不成立，不得执行 V15__drop_legacy_import_file_url.sql。
-- ---------------------------------------------------------------------------
SELECT COUNT(*) AS legacy_url_matched_questions
FROM question q
WHERE q.source_stored_file_id IS NULL
  AND q.source_file_url IS NOT NULL
  AND EXISTS (SELECT 1
              FROM document_import_task t
              WHERE t.stored_file_id IS NULL
                AND t.file_url = q.source_file_url
                AND t.import_type = 'QUESTION_BANK'
                AND t.status = 'PUBLISHED');

-- ---------------------------------------------------------------------------
-- 3. 歧义来源清单：同一来源对应多个已发布任务，需人工确认归属
-- ---------------------------------------------------------------------------
SELECT 'STORED_FILE' AS source_kind,
       CAST(t.stored_file_id AS CHAR) AS source_ref,
       COUNT(*) AS published_task_count
FROM document_import_task t
WHERE t.stored_file_id IS NOT NULL
  AND t.import_type = 'QUESTION_BANK'
  AND t.status = 'PUBLISHED'
GROUP BY t.stored_file_id
HAVING COUNT(*) > 1
UNION ALL
SELECT 'LEGACY_URL',
       t.file_url,
       COUNT(*)
FROM document_import_task t
WHERE t.stored_file_id IS NULL
  AND t.file_url IS NOT NULL
  AND t.import_type = 'QUESTION_BANK'
  AND t.status = 'PUBLISHED'
GROUP BY t.file_url
HAVING COUNT(*) > 1;

-- ---------------------------------------------------------------------------
-- 4. 待人工映射的题目明细（含来源 URL，属受控输出）
--    仅在确需逐条处理时执行；需要最小化暴露时可移除 source_file_url 列。
-- ---------------------------------------------------------------------------
SELECT q.id AS question_id,
       q.source_stored_file_id,
       q.source_file_url
FROM question q
WHERE (q.source_stored_file_id IS NULL
       AND q.source_file_url IS NOT NULL
       AND (SELECT COUNT(*)
            FROM document_import_task t
            WHERE t.stored_file_id IS NULL
              AND t.file_url = q.source_file_url
              AND t.import_type = 'QUESTION_BANK'
              AND t.status = 'PUBLISHED') <> 1)
   OR (q.source_stored_file_id IS NOT NULL
       AND (SELECT COUNT(*)
            FROM document_import_task t
            WHERE t.stored_file_id = q.source_stored_file_id
              AND t.import_type = 'QUESTION_BANK'
              AND t.status = 'PUBLISHED') <> 1)
ORDER BY q.id;
