-- Additive only: existing accounts and verified contact bindings remain unchanged.
CREATE TABLE account_registration (
    request_id varchar(36) NOT NULL,
    challenge_id varchar(36) NOT NULL,
    user_id bigint NOT NULL,
    created_at datetime(6) NOT NULL,
    PRIMARY KEY (request_id),
    UNIQUE KEY uk_account_registration_challenge (challenge_id),
    UNIQUE KEY uk_account_registration_user (user_id),
    CONSTRAINT fk_account_registration_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
