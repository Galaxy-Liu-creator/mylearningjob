ALTER TABLE `user`
    ADD COLUMN `must_change_password` TINYINT(1) NOT NULL DEFAULT 0 AFTER `deleted`,
    ADD COLUMN `session_version` BIGINT NOT NULL DEFAULT 0 AFTER `must_change_password`;

CREATE INDEX `idx_user_role_status` ON `user` (`role`, `status`);
