-- Additive upload history; V15 remains reserved for the separately gated legacy-column cleanup.
CREATE TABLE `import_upload` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `owner_user_id` BIGINT NOT NULL,
  `request_id` VARCHAR(64) NOT NULL,
  `file_name` VARCHAR(255) NOT NULL,
  `size_bytes` BIGINT NOT NULL,
  `import_type` VARCHAR(30) NOT NULL,
  `subject_id` BIGINT NULL,
  `category_id` BIGINT NULL,
  `task_id` BIGINT NULL,
  `status` VARCHAR(20) NOT NULL,
  `error_message` TEXT NULL,
  `failure_stage` VARCHAR(30) NULL,
  `lease_owner` VARCHAR(36) NULL,
  `lease_until` DATETIME(6) NULL,
  `version` BIGINT NOT NULL DEFAULT 0,
  `created_at` DATETIME(6) NOT NULL,
  `updated_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_upload_owner_request` (`owner_user_id`, `request_id`),
  UNIQUE KEY `uk_upload_task` (`task_id`),
  KEY `idx_upload_owner_created` (`owner_user_id`, `created_at`, `id`),
  KEY `idx_upload_status_lease` (`status`, `lease_until`),
  CONSTRAINT `fk_upload_owner` FOREIGN KEY (`owner_user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_upload_task` FOREIGN KEY (`task_id`) REFERENCES `document_import_task` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Old tasks remain queryable. LEGACY rows are never picked up by the new worker.
INSERT INTO `import_upload`
  (`owner_user_id`,`request_id`,`file_name`,`size_bytes`,`import_type`,`subject_id`,`category_id`,
   `task_id`,`status`,`error_message`,`created_at`,`updated_at`)
SELECT t.`owner_user_id`, CONCAT('legacy-',t.`id`), t.`file_name`, COALESCE(f.`size_bytes`,0),
       t.`import_type`, t.`subject_id`, t.`category_id`, t.`id`, 'LEGACY', t.`error_message`,
       t.`created_at`, COALESCE(t.`updated_at`,t.`created_at`)
FROM `document_import_task` t
LEFT JOIN `stored_file` f ON f.`id`=t.`stored_file_id`;
