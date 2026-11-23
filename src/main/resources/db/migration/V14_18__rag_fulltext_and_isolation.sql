-- V14.18: 学科 AI 助教 RAG 全文检索补全与学科隔离加固。
-- 1. learning_resource_block 全文索引扩展覆盖富文本精讲、要点与例题（替代 V3 仅含 title/summary 的索引）。
-- 2. question_option 新增内容全文索引，使选择题选项可参与召回。
-- 3. stored_file 增加可选 subject_id，支持助教临时附件绑定学科。
-- 4. 为存量已发布的短文档导入任务回填 document_chunk（此前仅 >12000 字长文档落库切片）。

ALTER TABLE `learning_resource_block`
  DROP INDEX `ft_block_text`;

ALTER TABLE `learning_resource_block`
  ADD FULLTEXT INDEX `ft_block_rich_text` (
    `title`,
    `summary`,
    `content_markdown`,
    `key_points_json`,
    `examples_json`,
    `worked_examples_json`
  ) WITH PARSER ngram;

ALTER TABLE `question_option`
  ADD FULLTEXT INDEX `ft_option_content` (`content`) WITH PARSER ngram;

ALTER TABLE `stored_file`
  ADD COLUMN `subject_id` BIGINT NULL AFTER `owner_user_id`,
  ADD KEY `idx_stored_file_subject` (`subject_id`);

INSERT INTO `document_chunk` (`task_id`, `chunk_index`, `content`, `token_count`, `created_at`)
SELECT t.`id`,
       0,
       TRIM(t.`extracted_text`),
       CHAR_LENGTH(TRIM(t.`extracted_text`)),
       COALESCE(t.`published_at`, t.`updated_at`, t.`created_at`, NOW())
FROM `document_import_task` t
WHERE t.`status` = 'PUBLISHED'
  AND t.`subject_id` IS NOT NULL
  AND t.`extracted_text` IS NOT NULL
  AND CHAR_LENGTH(TRIM(t.`extracted_text`)) > 0
  AND OCTET_LENGTH(TRIM(t.`extracted_text`)) <= 65000
  AND NOT EXISTS (
      SELECT 1 FROM `document_chunk` c WHERE c.`task_id` = t.`id`
  )
  AND (
      (t.`import_type` = 'LEARNING_RESOURCE'
       AND EXISTS (
           SELECT 1 FROM `learning_resource` r
           WHERE r.`task_id` = t.`id`
             AND r.`subject_id` = t.`subject_id`
             AND r.`status` = 'PUBLISHED'
       ))
      OR
      (t.`import_type` = 'QUESTION_BANK'
       AND t.`stored_file_id` IS NOT NULL
       AND EXISTS (
           SELECT 1 FROM `question` q
           WHERE q.`source_stored_file_id` = t.`stored_file_id`
             AND q.`status` = 1
       ))
  );
