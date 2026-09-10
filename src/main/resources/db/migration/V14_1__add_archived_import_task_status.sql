-- W0 历史导入任务归档状态。使用 14.1 保留已批准的 V15 专用于删除 file_url。
ALTER TABLE `document_import_task`
  MODIFY COLUMN `status`
    ENUM('AI_EXTRACTING','ARCHIVED','FAILED','PARSING','PUBLISHED','REVIEWING','UPLOADED')
    COLLATE utf8mb4_unicode_ci NOT NULL;