CREATE TABLE `file_cleanup_control_audit` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `action` VARCHAR(20) NOT NULL,
  `actor_user_id` BIGINT NOT NULL,
  `reason` VARCHAR(500) NOT NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_file_cleanup_control_audit_created` (`created_at`),
  CONSTRAINT `fk_file_cleanup_control_audit_actor` FOREIGN KEY (`actor_user_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
