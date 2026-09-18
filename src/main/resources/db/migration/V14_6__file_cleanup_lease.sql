-- 多实例文件清理租约。默认不持有租约，真实删除仍由应用配置 dry-run 门禁控制。
ALTER TABLE `file_cleanup_control`
  ADD COLUMN `lease_owner` VARCHAR(100) NULL AFTER `reason`,
  ADD COLUMN `lease_expires_at` DATETIME(6) NULL AFTER `lease_owner`,
  ADD COLUMN `lease_heartbeat_at` DATETIME(6) NULL AFTER `lease_expires_at`,
  ADD KEY `idx_file_cleanup_lease_expiry` (`lease_expires_at`);

ALTER TABLE `file_cleanup_run`
  MODIFY COLUMN `run_status` VARCHAR(30) NOT NULL,
  ADD COLUMN `lease_owner` VARCHAR(100) NULL AFTER `run_status`;

UPDATE `file_cleanup_run`
SET `lease_owner` = 'legacy'
WHERE `lease_owner` IS NULL;

ALTER TABLE `file_cleanup_run`
  MODIFY COLUMN `lease_owner` VARCHAR(100) NOT NULL;
