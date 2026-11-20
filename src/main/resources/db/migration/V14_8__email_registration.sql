-- Fail on normalized duplicates BEFORE changing user data. Run the documented
-- preflight and resolve conflicts before applying this migration to an existing DB.
DROP TEMPORARY TABLE IF EXISTS learning_email_unique_preflight;
CREATE TEMPORARY TABLE learning_email_unique_preflight (
    email varchar(100) COLLATE utf8mb4_unicode_ci NOT NULL PRIMARY KEY
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO learning_email_unique_preflight (email)
    SELECT LOWER(TRIM(email)) FROM `user` WHERE email IS NOT NULL AND TRIM(email) <> '';
DROP TEMPORARY TABLE learning_email_unique_preflight;

UPDATE `user` SET email = NULL WHERE email IS NOT NULL AND TRIM(email) = '';
UPDATE `user` SET email = LOWER(TRIM(email)) WHERE email IS NOT NULL;
ALTER TABLE `user` ADD UNIQUE KEY uk_user_email (email);

CREATE TABLE email_registration (
    request_id varchar(36) NOT NULL,
    verification_id varchar(36) NOT NULL,
    user_id bigint NOT NULL,
    email varchar(100) COLLATE utf8mb4_unicode_ci NOT NULL,
    created_at datetime(6) NOT NULL,
    PRIMARY KEY (request_id),
    UNIQUE KEY uk_email_registration_verification (verification_id),
    UNIQUE KEY uk_email_registration_user (user_id),
    CONSTRAINT fk_email_registration_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
