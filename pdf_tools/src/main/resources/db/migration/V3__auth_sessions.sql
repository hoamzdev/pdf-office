CREATE TABLE auth_sessions (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    user_id BIGINT NOT NULL,
    authentication_type VARCHAR(20) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    revoked TINYINT(1) NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_auth_sessions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT ck_auth_sessions_type CHECK (authentication_type IN ('WEB', 'OAUTH2')),
    INDEX idx_auth_sessions_user_id (user_id),
    INDEX idx_auth_sessions_expires_at (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE refresh_tokens
    ADD COLUMN session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL;

-- Preserve existing refresh-token records without rewriting earlier migrations.
UPDATE refresh_tokens SET session_id = UUID();
INSERT INTO auth_sessions (id, user_id, authentication_type, expires_at, revoked, created_at)
SELECT session_id, user_id, 'WEB', expires_at, revoked, created_at FROM refresh_tokens;

ALTER TABLE refresh_tokens
    MODIFY COLUMN session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    ADD CONSTRAINT fk_refresh_tokens_session FOREIGN KEY (session_id) REFERENCES auth_sessions(id) ON DELETE CASCADE;
