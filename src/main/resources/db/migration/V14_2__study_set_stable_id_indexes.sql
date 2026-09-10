-- W0 稳定 stored-file 套题分组的覆盖索引。
ALTER TABLE `answer_record`
  ADD INDEX `idx_record_user_question_correct_created`
    (`user_id`, `question_id`, `is_correct`, `created_at`);

ALTER TABLE `wrong_question`
  ADD INDEX `idx_wrong_user_resolved_question_last`
    (`user_id`, `resolved`, `question_id`, `last_wrong_at`);

ALTER TABLE `document_import_task`
  ADD INDEX `idx_import_task_type_status_source`
    (`import_type`, `status`, `stored_file_id`, `id`);