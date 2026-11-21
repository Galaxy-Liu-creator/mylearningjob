CREATE TABLE `user_ai_provider` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `name` VARCHAR(80) NOT NULL,
  `protocol` VARCHAR(20) NOT NULL,
  `base_url` VARCHAR(512) NOT NULL,
  `api_key_encrypted` TEXT NOT NULL,
  `api_key_hint` VARCHAR(32) NOT NULL,
  `models_json` TEXT NOT NULL,
  `enabled` TINYINT(1) NOT NULL DEFAULT 1,
  `last_latency_ms` INT NULL,
  `last_tested_at` DATETIME(6) NULL,
  `created_at` DATETIME(6) NOT NULL,
  `updated_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_user_ai_provider_user` (`user_id`, `id`),
  CONSTRAINT `fk_user_ai_provider_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `user_ai_preference` (
  `user_id` BIGINT NOT NULL,
  `active_provider_id` BIGINT NULL,
  `active_model` VARCHAR(120) NULL,
  `reasoning_effort` VARCHAR(16) NOT NULL DEFAULT 'high',
  `updated_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`user_id`),
  CONSTRAINT `fk_user_ai_pref_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_user_ai_pref_provider` FOREIGN KEY (`active_provider_id`) REFERENCES `user_ai_provider` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE `rag_qa_log`
  ADD COLUMN `model_label` VARCHAR(160) NULL AFTER `answer`;
