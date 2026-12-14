-- ============================================================================
-- V5__create_refresh_tokens_and_lockout_window.sql
-- Bổ sung bảng refresh_tokens (FR-AUTH-02, FR-AUTH-03)
-- và cột first_failed_login_at trên users để theo dõi cửa sổ 15 phút (BR-03)
-- Tương thích PostgreSQL 16 và H2 (MODE=PostgreSQL)
-- ============================================================================

ALTER TABLE users
    ADD COLUMN first_failed_login_at TIMESTAMP NULL;

CREATE TABLE refresh_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_id VARCHAR(64) NOT NULL UNIQUE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    revoked_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_refresh_tokens_user_revoked ON refresh_tokens (user_id, revoked);
CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens (expires_at);
