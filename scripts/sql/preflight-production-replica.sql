-- W0-D 生产数据副本只读预检。
-- 只能在经批准的数据副本或生产只读会话执行；不要把明细、真实 ID、URL、用户信息提交到仓库。
-- 本脚本只含事务设置、会话变量、SELECT 和 EXPLAIN ANALYZE，不得在生产/副本执行 DDL、DML、Flyway clean 或迁移。
--
-- 最低版本要求：MySQL 8.0。
--   第 3 段的锁等待查询使用 performance_schema.data_lock_waits / data_locks；
--   MySQL 8.0 已移除 INFORMATION_SCHEMA.INNODB_LOCKS 与 INNODB_LOCK_WAITS，不得改回。
--   information_schema.innodb_trx 在 8.0 仍然存在，继续使用。
--   performance_schema 必须为 ON（8.0 默认 ON）；若被关闭，第 3 段的两条锁查询会失败，
--   此时应记录「performance_schema 关闭，锁证据缺失」而不是删掉该段。

-- 注意 SET SESSION 不可省略：裸 `SET TRANSACTION READ ONLY` 只作用于下一个事务，
-- 且不会改变 @@session.transaction_read_only，第 0 段的自检会恒读到 0，
-- 按「任一值为 0 即停止」的规则运维每次都会被误停。已在 MySQL 9.1 实测确认。
SET SESSION TRANSACTION READ ONLY;
START TRANSACTION READ ONLY;

-- 0. 运行前置：operator 必须确认本会话和目标实例均为只读；任一值为 0 时停止执行并升级。
SELECT DATABASE() AS database_name,
       @@session.transaction_read_only AS session_read_only,
       @@global.read_only AS global_read_only,
       @@global.super_read_only AS global_super_read_only,
       VERSION() AS server_version,
       NOW(6) AS started_at;

-- 1. 重复与关联歧义：仅输出汇总数量。
SELECT 'DUPLICATE_STORED_FILE_STORAGE_KEY' AS check_name, COUNT(*) AS affected_groups
FROM (
    SELECT storage_key
    FROM stored_file
    GROUP BY storage_key
    HAVING COUNT(*) > 1
) duplicates;

SELECT 'MULTIPLE_PUBLISHED_TASKS_PER_STORED_FILE' AS check_name, COUNT(*) AS affected_groups
FROM (
    SELECT stored_file_id
    FROM document_import_task
    WHERE stored_file_id IS NOT NULL
      AND import_type = 'QUESTION_BANK'
      AND status = 'PUBLISHED'
    GROUP BY stored_file_id
    HAVING COUNT(*) > 1
) ambiguous;

SELECT 'MULTIPLE_PUBLISHED_TASKS_PER_LEGACY_URL' AS check_name, COUNT(*) AS affected_groups
FROM (
    SELECT file_url
    FROM document_import_task
    WHERE stored_file_id IS NULL
      AND file_url IS NOT NULL
      AND import_type = 'QUESTION_BANK'
      AND status = 'PUBLISHED'
    GROUP BY file_url
    HAVING COUNT(*) > 1
) ambiguous;

-- 2. 孤儿关系：只输出计数，明细须在受控会话按审批单独查询。
SELECT 'ORPHAN_STORED_FILE_OWNER' AS check_name, COUNT(*) AS affected_rows
FROM stored_file f LEFT JOIN user u ON u.id = f.owner_user_id
WHERE u.id IS NULL
UNION ALL
SELECT 'ORPHAN_IMPORT_TASK_OWNER', COUNT(*)
FROM document_import_task t LEFT JOIN user u ON u.id = t.owner_user_id
WHERE t.owner_user_id IS NOT NULL AND u.id IS NULL
UNION ALL
SELECT 'ORPHAN_IMPORT_TASK_STORED_FILE', COUNT(*)
FROM document_import_task t LEFT JOIN stored_file f ON f.id = t.stored_file_id
WHERE t.stored_file_id IS NOT NULL AND f.id IS NULL
UNION ALL
SELECT 'ORPHAN_QUESTION_STORED_FILE', COUNT(*)
FROM question q LEFT JOIN stored_file f ON f.id = q.source_stored_file_id
WHERE q.source_stored_file_id IS NOT NULL AND f.id IS NULL
UNION ALL
SELECT 'ORPHAN_ANSWER_RECORD_USER', COUNT(*)
FROM answer_record r LEFT JOIN user u ON u.id = r.user_id
WHERE u.id IS NULL
UNION ALL
SELECT 'ORPHAN_ANSWER_RECORD_QUESTION', COUNT(*)
FROM answer_record r LEFT JOIN question q ON q.id = r.question_id
WHERE q.id IS NULL
UNION ALL
SELECT 'ORPHAN_WRONG_QUESTION_USER', COUNT(*)
FROM wrong_question w LEFT JOIN user u ON u.id = w.user_id
WHERE u.id IS NULL
UNION ALL
SELECT 'ORPHAN_WRONG_QUESTION_QUESTION', COUNT(*)
FROM wrong_question w LEFT JOIN question q ON q.id = w.question_id
WHERE q.id IS NULL;

-- 3. 当时活跃事务、锁与锁等待；随后是受影响表的容量。
--    注意：innodb_trx 仍在 information_schema，锁与锁等待在 MySQL 8.0 已迁到 performance_schema。
SELECT 'ACTIVE_INNODB_TRANSACTIONS' AS check_name, COUNT(*) AS observed_count
FROM information_schema.innodb_trx
UNION ALL
SELECT 'ACTIVE_DATA_LOCKS', COUNT(*)
FROM performance_schema.data_locks
UNION ALL
SELECT 'ACTIVE_DATA_LOCK_WAITS', COUNT(*)
FROM performance_schema.data_lock_waits;

-- table_rows 对 InnoDB 是估算值，不可当作精确行数；精确计数请用第 1/2 段或对账脚本。
SELECT table_name,
       table_rows AS estimated_rows,
       data_length AS data_bytes,
       index_length AS index_bytes,
       (data_length + index_length) AS total_bytes
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN ('user', 'stored_file', 'document_import_task', 'question', 'answer_record', 'wrong_question')
ORDER BY total_bytes DESC;

-- ---------------------------------------------------------------------------
-- 4. 执行计划：验证 StudySetMapper 的 union all 派生表在真实数据上的物化形状。
--
--    这三段复刻 src/main/resources/mapper/StudySetMapper.xml 的 uniquePublishedQuestionBankTaskJoin
--    及其两个调用点（selectRecordSets / selectWrongSets）。口径必须与 mapper 保持一致：
--    concat('sid:'|'url:', ...) 两分支 union all -> group by source_key having count(*) = 1
--    -> 与 question 的 CASE 键 join。mapper 变更时本段必须同步。
--
--    读法与边界：
--      * 本段用于确认执行计划的**形状**——派生表是否被物化、是否退化为全表扫、
--        是否如 mapper 注释所述无法走 idx_import_task_stored_file / idx_import_task_file。
--      * 在小数据量副本上，actual time 数字**不构成性能结论**；规模成本必须在与生产同量级的
--        数据上重新测量。任务清单中「UNION ALL 物化成本可接受」一项在此之前不得关闭。
--      * EXPLAIN ANALYZE 会真实执行查询（只读），请在低峰窗口运行并记录总耗时。
--      * 输出可能包含 @sample_user_id 解析后的真实用户 ID 与 file_url 片段；
--        抄录进 update 前必须脱敏，只保留计划形状、行数量级与耗时。
-- ---------------------------------------------------------------------------

-- 取答题记录最多的用户作为代表性过滤值；只赋值给会话变量，不输出该 ID。
SET @sample_user_id = (
    SELECT user_id
    FROM answer_record
    GROUP BY user_id
    ORDER BY COUNT(*) DESC
    LIMIT 1
);

SELECT 'EXPLAIN_SAMPLE_USER_SELECTED' AS check_name,
       (@sample_user_id IS NOT NULL) AS has_sample_user;

-- 4.1 派生表单独的物化成本（不含任何调用点，便于把物化开销与外层分组开销分开读）。
EXPLAIN ANALYZE
SELECT source_key, MIN(id) AS id, MIN(file_name) AS file_name
FROM (
    SELECT CONCAT('sid:', stored_file_id) AS source_key, id, file_name
    FROM document_import_task
    WHERE stored_file_id IS NOT NULL
      AND import_type = 'QUESTION_BANK'
      AND status = 'PUBLISHED'
    UNION ALL
    SELECT CONCAT('url:', file_url) AS source_key, id, file_name
    FROM document_import_task
    WHERE stored_file_id IS NULL
      AND file_url IS NOT NULL
      AND import_type = 'QUESTION_BANK'
      AND status = 'PUBLISHED'
) candidate
GROUP BY source_key
HAVING COUNT(*) = 1;

-- 4.2 selectRecordSets 形状：答题记录按套题分组。
EXPLAIN ANALYZE
SELECT t.id AS task_id,
       t.file_name AS name,
       COUNT(*) AS record_count,
       COALESCE(SUM(CASE WHEN ar.is_correct = 1 THEN 1 ELSE 0 END), 0) AS correct_count,
       MAX(ar.created_at) AS last_at
FROM answer_record ar
JOIN question q ON q.id = ar.question_id
LEFT JOIN (
    SELECT source_key, MIN(id) AS id, MIN(file_name) AS file_name
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id, file_name
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url) AS source_key, id, file_name
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
) t ON t.source_key = CASE
                          WHEN q.source_stored_file_id IS NOT NULL
                              THEN CONCAT('sid:', q.source_stored_file_id)
                          WHEN q.source_file_url IS NOT NULL
                              THEN CONCAT('url:', q.source_file_url)
                      END
WHERE ar.user_id = @sample_user_id
GROUP BY t.id, t.file_name
ORDER BY last_at DESC;

-- 4.3 selectWrongSets 形状：错题按套题分组。
EXPLAIN ANALYZE
SELECT t.id AS task_id,
       t.file_name AS name,
       COUNT(*) AS wrong_count,
       MAX(w.last_wrong_at) AS last_wrong_at
FROM wrong_question w
JOIN question q ON q.id = w.question_id
LEFT JOIN (
    SELECT source_key, MIN(id) AS id, MIN(file_name) AS file_name
    FROM (
        SELECT CONCAT('sid:', stored_file_id) AS source_key, id, file_name
        FROM document_import_task
        WHERE stored_file_id IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
        UNION ALL
        SELECT CONCAT('url:', file_url) AS source_key, id, file_name
        FROM document_import_task
        WHERE stored_file_id IS NULL
          AND file_url IS NOT NULL
          AND import_type = 'QUESTION_BANK'
          AND status = 'PUBLISHED'
    ) candidate
    GROUP BY source_key
    HAVING COUNT(*) = 1
) t ON t.source_key = CASE
                          WHEN q.source_stored_file_id IS NOT NULL
                              THEN CONCAT('sid:', q.source_stored_file_id)
                          WHEN q.source_file_url IS NOT NULL
                              THEN CONCAT('url:', q.source_file_url)
                      END
WHERE w.user_id = @sample_user_id
GROUP BY t.id, t.file_name
ORDER BY last_wrong_at DESC;

ROLLBACK;
