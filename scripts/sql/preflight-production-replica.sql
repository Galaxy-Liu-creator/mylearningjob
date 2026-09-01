-- W0-D 生产数据副本只读预检。
-- 只能在经批准的数据副本或生产只读会话执行；不要把明细、真实 ID、URL、用户信息提交到仓库。
-- 本脚本只含事务设置、SELECT 和 EXPLAIN ANALYZE，不得在生产/副本执行 DDL、DML、Flyway clean 或迁移。

SET TRANSACTION READ ONLY;
START TRANSACTION READ ONLY;

-- 0. 运行前置：operator 必须确认本会话和目标实例均为只读；任一值为 0 时停止执行并升级。
SELECT DATABASE() AS database_name,
       @@session.transaction_read_only AS session_read_only,
       @@global.read_only AS global_read_only,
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

-- 3. 当时锁等待与受影响表的容量：记录执行时间、锁等待和 data/index bytes。
SELECT 'ACTIVE_INNODB_TRANSACTIONS' AS check_name, COUNT(*) AS observed_count
FROM information_schema.innodb_trx
UNION ALL
SELECT 'ACTIVE_INNODB_LOCK_WAITS', COUNT(*)
FROM information_schema.innodb_lock_waits;

SELECT table_name,
       table_rows,
       data_length AS data_bytes,
       index_length AS index_bytes,
       (data_length + index_length) AS total_bytes
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN ('user', 'stored_file', 'document_import_task', 'question', 'answer_record', 'wrong_question')
ORDER BY total_bytes DESC;

-- 4. 执行计划：仅在业务低峰窗口运行并记录总耗时。不要提交 EXPLAIN 的真实过滤值或明细。
EXPLAIN ANALYZE
SELECT q.id
FROM question q
LEFT JOIN document_import_task t
  ON q.source_stored_file_id IS NOT NULL
 AND q.source_stored_file_id = t.stored_file_id
 AND t.import_type = 'QUESTION_BANK'
 AND t.status = 'PUBLISHED'
WHERE q.source_stored_file_id IS NOT NULL
GROUP BY q.id
LIMIT 1000;

ROLLBACK;
