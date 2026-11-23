-- V14_17: 讲义阅读续读书签字段（精确记录上次离开时的板块位置、滚动进度与是否已读完）

ALTER TABLE resource_reading_record
    ADD COLUMN current_block_sort INT NOT NULL DEFAULT 0 COMMENT '最近一次离开时的板块序号（1-based，可更新回退）' AFTER last_block_sort,
    ADD COLUMN scroll_ratio DECIMAL(5,4) NOT NULL DEFAULT 0.0000 COMMENT '最近一次离开时的滚动进度（0.0000-1.0000）' AFTER current_block_sort,
    ADD COLUMN completed TINYINT(1) NOT NULL DEFAULT 0 COMMENT '最近一次阅读是否已读完（1=已读完）' AFTER scroll_ratio;

UPDATE resource_reading_record
SET current_block_sort = last_block_sort
WHERE current_block_sort = 0 AND last_block_sort > 0;
