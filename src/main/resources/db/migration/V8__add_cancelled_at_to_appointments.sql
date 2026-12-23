-- ============================================================================
-- V8: Bổ sung cột cancelled_at cho bảng appointments phục vụ FR-BOK-03 (T18)
-- Tương thích PostgreSQL 16 & H2 (MODE=PostgreSQL)
-- ============================================================================

ALTER TABLE appointments
    ADD COLUMN cancelled_at TIMESTAMP NULL;
