-- V14.15: 学习资源富内容扩展（精讲 Markdown、典型例题、重要配图）与受控图片资产关联表

ALTER TABLE learning_resource_block
    ADD COLUMN content_markdown MEDIUMTEXT NULL COMMENT '详尽原理解析（Markdown）' AFTER summary,
    ADD COLUMN worked_examples_json MEDIUMTEXT NULL COMMENT '典型例题JSON数组' AFTER examples_json,
    ADD COLUMN images_json TEXT NULL COMMENT '关联配图JSON数组' AFTER worked_examples_json;

CREATE TABLE document_import_asset (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL COMMENT '导入任务ID',
    asset_key VARCHAR(40) NOT NULL COMMENT '文档内图片占位标识，如 IMG_1',
    stored_file_id BIGINT NOT NULL COMMENT '受控图片文件ID',
    page_no INT NULL COMMENT '来源页码（从1起）',
    width INT NULL COMMENT '图片像素宽',
    height INT NULL COMMENT '图片像素高',
    created_at DATETIME NOT NULL COMMENT '创建时间',
    UNIQUE KEY uk_import_asset_task_key (task_id, asset_key),
    KEY idx_import_asset_task (task_id),
    KEY idx_import_asset_stored_file (stored_file_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='导入任务提取的受控图片资产';

CREATE TABLE learning_resource_asset (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    resource_id BIGINT NOT NULL COMMENT '学习资源ID',
    stored_file_id BIGINT NOT NULL COMMENT '受控图片文件ID',
    created_at DATETIME NOT NULL COMMENT '创建时间',
    UNIQUE KEY uk_resource_asset (resource_id, stored_file_id),
    KEY idx_resource_asset_resource (resource_id),
    KEY idx_resource_asset_stored_file (stored_file_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='已发布学习资源关联的受控图片资产';
