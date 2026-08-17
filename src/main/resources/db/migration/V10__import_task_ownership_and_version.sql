ALTER TABLE `document_import_task`
    ADD COLUMN `owner_user_id` BIGINT NULL AFTER `id`,
    ADD COLUMN `version` BIGINT NOT NULL DEFAULT 0 AFTER `owner_user_id`;

CREATE INDEX `idx_import_task_owner_subject`
    ON `document_import_task` (`owner_user_id`, `subject_id`, `created_at`);
