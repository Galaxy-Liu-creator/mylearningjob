-- Additive subject creation/review support. V15 remains reserved for legacy cleanup.
CREATE TABLE subject_name_claim (
  normalized_name VARCHAR(100) NOT NULL,
  subject_id BIGINT NULL,
  PRIMARY KEY (normalized_name),
  KEY idx_subject_claim_subject (subject_id),
  CONSTRAINT fk_subject_claim_subject FOREIGN KEY (subject_id) REFERENCES subject(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Only unambiguous names are claimed. Duplicate historical subjects remain untouched.
INSERT INTO subject_name_claim(normalized_name, subject_id)
SELECT LOWER(TRIM(name)), MIN(id) FROM subject
GROUP BY LOWER(TRIM(name)) HAVING COUNT(*) = 1;

ALTER TABLE category
  ADD COLUMN subject_id BIGINT NULL,
  ADD COLUMN root_subject_id BIGINT GENERATED ALWAYS AS (IF(parent_id IS NULL, subject_id, NULL)) STORED,
  ADD UNIQUE KEY uk_category_subject_root (root_subject_id),
  ADD UNIQUE KEY uk_category_subject_parent_name (subject_id, parent_id, name),
  ADD KEY idx_category_subject (subject_id),
  ADD CONSTRAINT fk_category_subject FOREIGN KEY (subject_id) REFERENCES subject(id) ON DELETE RESTRICT;

CREATE TABLE subject_application (
  id BIGINT NOT NULL AUTO_INCREMENT,
  owner_user_id BIGINT NOT NULL,
  name VARCHAR(50) NOT NULL,
  status VARCHAR(20) NOT NULL,
  subject_id BIGINT NULL,
  reviewer_user_id BIGINT NULL,
  reason VARCHAR(500) NULL,
  reviewed_at DATETIME(6) NULL,
  version BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY(id),
  KEY idx_subject_application_owner (owner_user_id, id),
  KEY idx_subject_application_status (status, id),
  CONSTRAINT fk_subject_application_owner FOREIGN KEY(owner_user_id) REFERENCES user(id) ON DELETE RESTRICT,
  CONSTRAINT fk_subject_application_subject FOREIGN KEY(subject_id) REFERENCES subject(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE import_upload
  ADD COLUMN request_fingerprint CHAR(64) NULL,
  ADD COLUMN subject_application_id BIGINT NULL,
  ADD COLUMN requested_subject_name VARCHAR(50) NULL,
  ADD COLUMN requested_category_name VARCHAR(50) NULL,
  ADD CONSTRAINT fk_upload_subject_application FOREIGN KEY(subject_application_id) REFERENCES subject_application(id) ON DELETE RESTRICT;

ALTER TABLE document_import_task
  ADD COLUMN subject_application_id BIGINT NULL,
  ADD COLUMN requested_category_name VARCHAR(50) NULL,
  ADD COLUMN review_reason VARCHAR(500) NULL,
  ADD CONSTRAINT fk_task_subject_application FOREIGN KEY(subject_application_id) REFERENCES subject_application(id) ON DELETE RESTRICT,
  MODIFY COLUMN status ENUM('AI_EXTRACTING','FAILED','PARSING','PUBLISHED','REVIEWING','UPLOADED','ARCHIVED','REJECTED') NOT NULL;

CREATE TABLE subject_catalog_audit (
  id BIGINT NOT NULL AUTO_INCREMENT,
  object_type VARCHAR(30) NOT NULL,
  object_id BIGINT NOT NULL,
  actor_user_id BIGINT NOT NULL,
  action VARCHAR(40) NOT NULL,
  before_summary VARCHAR(500) NULL,
  after_summary VARCHAR(500) NULL,
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY(id),
  KEY idx_catalog_audit_object (object_type, object_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
