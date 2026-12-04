ALTER TABLE users
    ADD COLUMN display_name VARCHAR(120) NULL AFTER username,
    ADD COLUMN avatar_url VARCHAR(512) NULL AFTER email;
