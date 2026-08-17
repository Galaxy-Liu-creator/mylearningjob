CREATE TABLE `auth_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `sid` CHAR(36) NOT NULL,
  `user_id` BIGINT NOT NULL,
  `refresh_token_hash` CHAR(64) NOT NULL,
  `device_summary` VARCHAR(200) NOT NULL,
  `user_agent_hash` CHAR(64) NOT NULL,
  `ip_address` VARCHAR(64) NULL,
  `created_at` DATETIME(6) NOT NULL,
  `last_active_at` DATETIME(6) NOT NULL,
  `expires_at` DATETIME(6) NOT NULL,
  `revoked_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_auth_session_sid` (`sid`),
  KEY `idx_auth_session_user_active` (`user_id`, `revoked_at`, `expires_at`),
  CONSTRAINT `fk_auth_session_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
