CREATE TABLE `stored_file` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `owner_user_id` BIGINT NOT NULL,
  `purpose` VARCHAR(40) NOT NULL,
  `original_name` VARCHAR(255) NOT NULL,
  `storage_key` VARCHAR(255) NOT NULL,
  `detected_media_type` VARCHAR(150) NOT NULL,
  `size_bytes` BIGINT NOT NULL,
  `sha256` CHAR(64) NOT NULL,
  `status` VARCHAR(20) NOT NULL,
  `expires_at` DATETIME(6) NULL,
  `created_at` DATETIME(6) NOT NULL,
  `updated_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_stored_file_storage_key` (`storage_key`),
  KEY `idx_stored_file_owner_created` (`owner_user_id`, `created_at`),
  KEY `idx_stored_file_status_expiry` (`status`, `expires_at`),
  CONSTRAINT `fk_stored_file_owner` FOREIGN KEY (`owner_user_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE `document_import_task`
  ADD COLUMN `stored_file_id` BIGINT NULL AFTER `owner_user_id`,
  ADD COLUMN `reviewer_user_id` BIGINT NULL AFTER `stored_file_id`,
  ADD COLUMN `published_at` DATETIME(6) NULL AFTER `updated_at`,
  MODIFY COLUMN `file_url` VARCHAR(500) NULL;

-- 旧任务保留并归属到现有最早的管理员（没有管理员时归属最早用户）。
UPDATE `document_import_task` t
SET t.`owner_user_id` = (
  SELECT candidate.`id` FROM (
    SELECT u.`id`
    FROM `user` u
    ORDER BY CASE WHEN u.`role` = 'ROLE_ADMIN' THEN 0 ELSE 1 END, u.`id`
    LIMIT 1
  ) candidate
)
WHERE t.`owner_user_id` IS NULL;

ALTER TABLE `document_import_task`
  MODIFY COLUMN `owner_user_id` BIGINT NOT NULL,
  ADD KEY `idx_import_task_stored_file` (`stored_file_id`),
  ADD KEY `idx_import_task_reviewer` (`reviewer_user_id`),
  ADD CONSTRAINT `fk_import_task_owner` FOREIGN KEY (`owner_user_id`) REFERENCES `user` (`id`),
  ADD CONSTRAINT `fk_import_task_stored_file` FOREIGN KEY (`stored_file_id`) REFERENCES `stored_file` (`id`),
  ADD CONSTRAINT `fk_import_task_reviewer` FOREIGN KEY (`reviewer_user_id`) REFERENCES `user` (`id`);

CREATE TABLE `import_task_audit_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `task_id` BIGINT NOT NULL,
  `actor_user_id` BIGINT NOT NULL,
  `action` VARCHAR(40) NOT NULL,
  `before_summary` TEXT NULL,
  `after_summary` TEXT NULL,
  `client_ip` VARCHAR(64) NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_import_audit_task_created` (`task_id`, `created_at`),
  KEY `idx_import_audit_actor_created` (`actor_user_id`, `created_at`),
  CONSTRAINT `fk_import_audit_task` FOREIGN KEY (`task_id`) REFERENCES `document_import_task` (`id`),
  CONSTRAINT `fk_import_audit_actor` FOREIGN KEY (`actor_user_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE `learning_resource` ADD COLUMN `stored_file_id` BIGINT NULL AFTER `file_url`;
ALTER TABLE `question` ADD COLUMN `source_stored_file_id` BIGINT NULL AFTER `source_file_url`;
