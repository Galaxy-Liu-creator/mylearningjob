-- V14_16: 讲义阅读学习记录表（按用户×讲义×自然日数据库级幂等聚合，纳入学习总览、学习日历、连续学习与学习记录）

CREATE TABLE resource_reading_record (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL COMMENT '阅读用户 ID',
    resource_id BIGINT NOT NULL COMMENT '学习资源（讲义）ID',
    subject_id BIGINT NOT NULL COMMENT '所属学科 ID',
    study_date DATE NOT NULL COMMENT '自然日（按天去重聚合）',
    read_seconds INT NOT NULL DEFAULT 0 COMMENT '当日累计有效阅读时长（秒，封顶 86400）',
    last_block_sort INT NOT NULL DEFAULT 0 COMMENT '当日最深阅读板块序号（1-based）',
    total_blocks INT NOT NULL DEFAULT 0 COMMENT '讲义总板块数快照',
    view_count INT NOT NULL DEFAULT 1 COMMENT '当日打开次数',
    first_read_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_read_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_resource_reading_user_res_day (user_id, resource_id, study_date),
    KEY idx_resource_reading_user_date (user_id, study_date),
    KEY idx_resource_reading_user_last (user_id, last_read_at),
    KEY idx_resource_reading_user_subject (user_id, subject_id, last_read_at),
    KEY idx_resource_reading_resource (resource_id),
    CONSTRAINT fk_resource_reading_user FOREIGN KEY (user_id) REFERENCES `user`(id) ON DELETE CASCADE,
    CONSTRAINT fk_resource_reading_resource FOREIGN KEY (resource_id) REFERENCES learning_resource(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='讲义阅读学习记录';
