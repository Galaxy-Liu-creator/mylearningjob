ALTER TABLE `stored_file`
  ADD COLUMN `visibility` VARCHAR(30) NOT NULL DEFAULT 'PRIVATE' AFTER `status`,
  ADD COLUMN `expiry_reason` VARCHAR(40) NULL AFTER `expires_at`,
  ADD KEY `idx_stored_file_visibility_status` (`visibility`, `status`);

UPDATE `stored_file`
SET `visibility` = 'PRIVATE'
WHERE `visibility` IS NULL OR `visibility` <> 'PRIVATE';

CREATE TABLE `stored_file_publication_audit` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `stored_file_id` BIGINT NOT NULL,
  `action` VARCHAR(20) NOT NULL,
  `actor_user_id` BIGINT NOT NULL,
  `reference_type` VARCHAR(80) NOT NULL,
  `reference_id` BIGINT NOT NULL,
  `reason` VARCHAR(500) NOT NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_file_publication_file_created` (`stored_file_id`, `created_at`),
  KEY `idx_file_publication_actor_created` (`actor_user_id`, `created_at`),
  CONSTRAINT `fk_file_publication_file` FOREIGN KEY (`stored_file_id`) REFERENCES `stored_file` (`id`),
  CONSTRAINT `fk_file_publication_actor` FOREIGN KEY (`actor_user_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `file_cleanup_control` (
  `id` TINYINT NOT NULL,
  `enabled` TINYINT(1) NOT NULL,
  `updated_by_user_id` BIGINT NULL,
  `reason` VARCHAR(500) NULL,
  `updated_at` DATETIME(6) NOT NULL,
  `version` BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_file_cleanup_control_actor` FOREIGN KEY (`updated_by_user_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO `file_cleanup_control` (`id`, `enabled`, `updated_by_user_id`, `reason`, `updated_at`, `version`)
VALUES (1, 1, NULL, 'migration default', CURRENT_TIMESTAMP(6), 0)
ON DUPLICATE KEY UPDATE `id` = `id`;

CREATE TABLE `file_cleanup_run` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `dry_run` TINYINT(1) NOT NULL,
  `run_status` VARCHAR(20) NOT NULL,
  `candidate_count` INT NOT NULL DEFAULT 0,
  `protected_count` INT NOT NULL DEFAULT 0,
  `deleted_count` INT NOT NULL DEFAULT 0,
  `failed_count` INT NOT NULL DEFAULT 0,
  `candidate_bytes` BIGINT NOT NULL DEFAULT 0,
  `protected_bytes` BIGINT NOT NULL DEFAULT 0,
  `reclaimed_bytes` BIGINT NOT NULL DEFAULT 0,
  `started_at` DATETIME(6) NOT NULL,
  `finished_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`),
  KEY `idx_file_cleanup_run_started` (`started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `file_cleanup_item_audit` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT NOT NULL,
  `stored_file_id` BIGINT NOT NULL,
  `file_status` VARCHAR(20) NOT NULL,
  `expiry_reason` VARCHAR(40) NULL,
  `reference_state` VARCHAR(40) NOT NULL,
  `action` VARCHAR(20) NOT NULL,
  `redacted_summary` VARCHAR(160) NOT NULL,
  `error_category` VARCHAR(120) NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_file_cleanup_item_run` (`run_id`),
  KEY `idx_file_cleanup_item_file_created` (`stored_file_id`, `created_at`),
  CONSTRAINT `fk_file_cleanup_item_run` FOREIGN KEY (`run_id`) REFERENCES `file_cleanup_run` (`id`),
  CONSTRAINT `fk_file_cleanup_item_file` FOREIGN KEY (`stored_file_id`) REFERENCES `stored_file` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE `learning_resource`
  ADD KEY `idx_learning_resource_stored_file` (`stored_file_id`);

ALTER TABLE `question`
  ADD KEY `idx_question_source_stored_file` (`source_stored_file_id`);

UPDATE `learning_resource` r
JOIN `document_import_task` t ON t.`id` = r.`task_id`
SET r.`stored_file_id` = t.`stored_file_id`
WHERE r.`stored_file_id` IS NULL AND t.`stored_file_id` IS NOT NULL;
