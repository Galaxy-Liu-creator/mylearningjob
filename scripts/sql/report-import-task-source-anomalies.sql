-- W0.5 DATA-002 只读对账：在数据副本或生产只读会话中执行。
-- 输出仅用于人工映射；不要把结果或真实来源 URL 提交到仓库。
--
-- 分段与授权边界（运行手册 §4 按本编号执行）：
--   §1 分类汇总            非受控，可直接抄录
--   §2 V15 门禁判定        非受控，可直接抄录
--   §3 歧义来源分布        非受控，可直接抄录（只有组数与分布，无 URL/ID）
--   §4 歧义来源清单        ★ 受控：返回真实 file_url，需数据所有者审批
--   §5 待映射题目明细      ★ 受控：返回真实 question_id 与 file_url，需数据所有者审批
-- 常规收口只需执行 §1–§3。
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
-- 3. 歧义来源分布【非受控输出，可直接抄录】
--    只给出歧义来源的组数与「一个来源挂几个已发布任务」的分布，不含任何 URL 或 ID。
--    日常收口与复查快照用本段即可；只有确需逐组人工归属时才继续执行第 4 段。
-- ---------------------------------------------------------------------------
SELECT source_kind,
       published_task_count,
       COUNT(*) AS ambiguous_source_groups
FROM (
    SELECT 'STORED_FILE' AS source_kind, COUNT(*) AS published_task_count
    FROM document_import_task t
    WHERE t.stored_file_id IS NOT NULL
      AND t.import_type = 'QUESTION_BANK'
      AND t.status = 'PUBLISHED'
    GROUP BY t.stored_file_id
    HAVING COUNT(*) > 1
    UNION ALL
    SELECT 'LEGACY_URL', COUNT(*)
    FROM document_import_task t
    WHERE t.stored_file_id IS NULL
      AND t.file_url IS NOT NULL
      AND t.import_type = 'QUESTION_BANK'
      AND t.status = 'PUBLISHED'
    GROUP BY t.file_url
    HAVING COUNT(*) > 1
) ambiguous
GROUP BY source_kind, published_task_count
ORDER BY source_kind, published_task_count;

-- ---------------------------------------------------------------------------
-- 4. 歧义来源清单【★ 受控输出：LEGACY_URL 行会返回真实 file_url 原值】
--    与第 5 段同级，需数据所有者审批后才可执行；结果不得进入仓库、update 或聊天记录。
--    只需要规模而不需要逐组归属时，请改用第 3 段。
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
-- 5. 待人工映射的题目明细【★ 受控输出：返回真实 question_id 与 source_file_url】
--    仅在确需逐条处理时执行；需数据所有者审批。需要最小化暴露时可移除 source_file_url 列。
--    结果只留在受控系统，不得进入仓库、update 或聊天记录。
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
