-- =============================================================================
-- V7: Hỗ trợ đăng nhập / đăng ký bên thứ ba (OAuth2: Google, Facebook)
-- Tương thích PostgreSQL 16 & H2 (MODE=PostgreSQL)
-- =============================================================================

ALTER TABLE users
    ADD COLUMN auth_provider VARCHAR(20) NOT NULL DEFAULT 'LOCAL';

ALTER TABLE users
    ADD COLUMN provider_id VARCHAR(150) NULL;

ALTER TABLE users
    ADD CONSTRAINT chk_users_auth_provider CHECK (auth_provider IN ('LOCAL', 'GOOGLE', 'FACEBOOK'));

CREATE INDEX idx_users_auth_provider_id ON users (auth_provider, provider_id);
