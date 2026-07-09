-- 套题相关等值查询补索引：
-- 题目与套题以 question.source_file_url = document_import_task.file_url 关联，
-- 套题浏览/发布归属/删除套题（清空或下架题目）均按 URL 等值过滤，此前走全表扫描。
-- URL 列为 VARCHAR(500)，utf8mb4 下取 191 前缀（含日期目录 + UUID 文件名，前缀已足够区分），
-- 兼容 767 字节索引长度限制的行格式。

ALTER TABLE `question`
  ADD INDEX `idx_question_source_file` (`source_file_url`(191));

ALTER TABLE `document_import_task`
  ADD INDEX `idx_import_task_file` (`file_url`(191));
