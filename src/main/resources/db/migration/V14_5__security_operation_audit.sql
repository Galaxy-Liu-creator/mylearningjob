-- 离线安全恢复审计。审批引用是一次性幂等边界，不保存密码或密码哈希。
CREATE TABLE `security_operation_audit` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `operation_type` VARCHAR(40) NOT NULL,
  `status` VARCHAR(20) NOT NULL,
  `target_user_id` BIGINT NULL,
  `target_username` VARCHAR(50) NOT NULL,
  `operator_identifier` VARCHAR(100) NOT NULL,
  `approval_reference` VARCHAR(100) NOT NULL,
  `reason` VARCHAR(500) NOT NULL,
  `error_category` VARCHAR(80) NULL,
  `started_at` DATETIME(6) NOT NULL,
  `completed_at` DATETIME(6) NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_security_operation_approval` (`approval_reference`),
  KEY `idx_security_operation_status_started` (`status`, `started_at`),
  CONSTRAINT `fk_security_operation_target_user`
    FOREIGN KEY (`target_user_id`) REFERENCES `user` (`id`) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
