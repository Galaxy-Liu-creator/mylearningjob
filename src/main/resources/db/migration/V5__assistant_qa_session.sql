-- AI 助教会话化：新增 rag_qa_session 会话表，问答日志挂接 session_id。
-- 历史回溯从「按用户+学科的扁平游标分页」升级为「会话列表 + 会话内消息」，
-- 支持新建/重命名/删除会话；存量日志按 用户+学科 归入一个「早期对话」会话。

CREATE TABLE `rag_qa_session` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `user_id`    BIGINT       NOT NULL,
  `subject_id` BIGINT       NOT NULL,
  `title`      VARCHAR(100) NOT NULL,
  `created_at` DATETIME     NOT NULL,
  `updated_at` DATETIME     NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qasession_user_subject` (`user_id`, `subject_id`, `updated_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT 'AI 助教会话';

ALTER TABLE `rag_qa_log`
  ADD COLUMN `session_id` BIGINT NULL AFTER `subject_id`,
  ADD INDEX `idx_qalog_session` (`session_id`, `id`),
  -- 游标分页查询已被「会话内消息」查询取代，撤掉 V4 的组合索引
  DROP INDEX `idx_qalog_user_subject`;

-- 存量问答（无会话概念时期）按 用户+学科 各归入一个「早期对话」会话
INSERT INTO `rag_qa_session` (`user_id`, `subject_id`, `title`, `created_at`, `updated_at`)
SELECT `user_id`, `subject_id`, '早期对话', MIN(`created_at`), MAX(`created_at`)
FROM `rag_qa_log`
GROUP BY `user_id`, `subject_id`;

UPDATE `rag_qa_log` l
JOIN `rag_qa_session` s ON s.`user_id` = l.`user_id` AND s.`subject_id` = l.`subject_id`
SET l.`session_id` = s.`id`;
