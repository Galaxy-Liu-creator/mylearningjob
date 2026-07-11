-- V8: 个人设置 V2 —— 登录日志表 + 用户简介/软删除字段
ALTER TABLE `user`
    ADD COLUMN `bio` VARCHAR(200) NULL COMMENT '个人简介' AFTER `avatar`,
    ADD COLUMN `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '软删除标记 0=正常 1=已注销';

CREATE INDEX idx_user_deleted ON `user` (`deleted`);

CREATE TABLE `login_log` (
    `id`         BIGINT       NOT NULL AUTO_INCREMENT,
    `user_id`    BIGINT       NOT NULL,
    `ip`         VARCHAR(45)  NULL COMMENT '客户端 IP（X-Forwarded-For 首段）',
    `user_agent` VARCHAR(500) NULL,
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_login_log_user` (`user_id`, `created_at` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录日志';
