-- ============================================================================
-- V9__hardening_concurrency_security.sql
-- Bổ sung Optimistic Locking (@Version) cho appointments, doctor_leaves,
-- medical_records, users, refresh_tokens; cột tokens_valid_after chống dùng lại
-- Access Token sau logout/đổi mật khẩu; và sequence sinh mã duy nhất an toàn đồng thời.
-- Tương thích PostgreSQL 16 và H2 (MODE=PostgreSQL)
-- ============================================================================

ALTER TABLE appointments
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE doctor_leaves
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE medical_records
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE users
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE users
    ADD COLUMN tokens_valid_after TIMESTAMP NULL;

ALTER TABLE refresh_tokens
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

CREATE SEQUENCE IF NOT EXISTS seq_appointment_code START WITH 100 INCREMENT BY 1;
CREATE SEQUENCE IF NOT EXISTS seq_patient_code START WITH 100 INCREMENT BY 1;
