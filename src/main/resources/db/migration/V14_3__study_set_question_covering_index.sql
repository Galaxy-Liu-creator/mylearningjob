-- W0 套题聚合按 question.id 回查来源时使用更小的覆盖索引，避免读取完整题目行。
ALTER TABLE `question`
  ADD INDEX `idx_question_id_source_category`
    (`id`, `source_stored_file_id`, `category_id`);