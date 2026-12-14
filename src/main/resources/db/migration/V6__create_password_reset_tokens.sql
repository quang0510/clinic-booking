-- ============================================================================
-- V6__create_password_reset_tokens.sql
-- Bổ sung bảng password_reset_tokens phục vụ khôi phục mật khẩu (FR-AUTH-05)
-- Token ngẫu nhiên 256-bit lưu dưới dạng SHA-256 hash, hiệu lực 15 phút, dùng 1 lần
-- Tương thích PostgreSQL 16 và H2 (MODE=PostgreSQL)
-- ============================================================================

CREATE TABLE password_reset_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    used_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_password_reset_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_password_reset_tokens_user_used ON password_reset_tokens (user_id, used);
CREATE INDEX idx_password_reset_tokens_expires_at ON password_reset_tokens (expires_at);
