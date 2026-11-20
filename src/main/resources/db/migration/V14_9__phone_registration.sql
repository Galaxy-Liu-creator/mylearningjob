-- Abort on existing active-number collisions before changing data. Resolve manually;
-- never merge accounts or select a winner during migration.
DROP TEMPORARY TABLE IF EXISTS learning_phone_unique_preflight;
CREATE TEMPORARY TABLE learning_phone_unique_preflight (
    phone varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL PRIMARY KEY
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO learning_phone_unique_preflight (phone)
    SELECT TRIM(phone) FROM `user` WHERE deleted = 0 AND phone IS NOT NULL AND TRIM(phone) <> '';
DROP TEMPORARY TABLE learning_phone_unique_preflight;

UPDATE `user` SET phone = NULLIF(TRIM(phone), '') WHERE deleted = 0 AND phone IS NOT NULL;
ALTER TABLE `user`
    ADD COLUMN active_phone varchar(20) GENERATED ALWAYS AS
        (CASE WHEN deleted = 0 THEN NULLIF(TRIM(phone), '') ELSE NULL END) STORED,
    ADD UNIQUE KEY uk_user_active_phone (active_phone);

CREATE TABLE phone_registration (
    request_id varchar(36) NOT NULL,
    verification_id varchar(36) NOT NULL,
    user_id bigint NOT NULL,
    phone varchar(20) NOT NULL,
    created_at datetime(6) NOT NULL,
    PRIMARY KEY (request_id),
    UNIQUE KEY uk_phone_registration_verification (verification_id),
    UNIQUE KEY uk_phone_registration_user (user_id),
    CONSTRAINT fk_phone_registration_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
