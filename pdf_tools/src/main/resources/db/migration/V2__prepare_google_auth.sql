-- Google-only users have no local password. Password login must reject NULL hashes.
ALTER TABLE users MODIFY COLUMN password_hash VARCHAR(100) NULL;

-- A user may have both a local password and a linked Google identity.
-- Use Google's stable sub claim, never email, as the external account identifier.
CREATE TABLE oauth_identities (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    provider VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    provider_subject VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_oauth_identities_provider CHECK (provider IN ('GOOGLE')),
    CONSTRAINT uk_oauth_identities_subject UNIQUE (provider, provider_subject),
    CONSTRAINT uk_oauth_identities_user_provider UNIQUE (user_id, provider),
    CONSTRAINT fk_oauth_identities_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
