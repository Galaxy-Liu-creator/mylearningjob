-- Align document_import_task.file_type with stored_file.detected_media_type (VARCHAR(150))
-- so OOXML MIME types (.pptx = 73 chars, .docx = 71 chars) are persisted without truncation.
ALTER TABLE `document_import_task`
  MODIFY COLUMN `file_type` VARCHAR(150) NULL;
