-- ============================================================================
-- V3__full_schema.sql
-- Hệ thống Đặt lịch phòng khám (CABS)
-- Bổ sung 12 bảng còn lại theo ERD Mục 7 SRS (cùng bảng specialties ở V1 = 13 bảng)
-- Tương thích PostgreSQL 16 và H2 (MODE=PostgreSQL)
-- ============================================================================

-- 1. Bảng users (tài khoản 4 vai trò: PATIENT, DOCTOR, RECEPTIONIST, ADMIN)
CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(150) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    role VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    failed_login_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMP NULL,
    last_login_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_users_role CHECK (role IN ('PATIENT', 'DOCTOR', 'RECEPTIONIST', 'ADMIN')),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_users_failed_attempts CHECK (failed_login_attempts >= 0)
);

CREATE INDEX idx_users_role_status ON users (role, status);
CREATE INDEX idx_users_phone ON users (phone);

-- 2. Bảng patients (hồ sơ bệnh nhân; user_id NULL cho khách walk-in)
CREATE TABLE patients (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NULL UNIQUE,
    patient_code VARCHAR(30) NOT NULL UNIQUE,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    date_of_birth DATE NULL,
    gender VARCHAR(10) NULL,
    address VARCHAR(255) NULL,
    blood_type VARCHAR(10) NOT NULL DEFAULT 'UNKNOWN',
    allergies TEXT NULL,
    chronic_conditions TEXT NULL,
    emergency_contact_name VARCHAR(100) NULL,
    emergency_contact_phone VARCHAR(20) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_patients_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_patients_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER'))
);

CREATE INDEX idx_patients_phone ON patients (phone);
CREATE INDEX idx_patients_full_name ON patients (full_name);

-- 3. Bảng doctors (hồ sơ bác sĩ, liên kết 1-1 với users và N-1 với specialties)
CREATE TABLE doctors (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    specialty_id BIGINT NOT NULL,
    title VARCHAR(50) NOT NULL,
    license_number VARCHAR(50) NOT NULL UNIQUE,
    years_of_experience INT NOT NULL DEFAULT 0,
    consultation_fee DECIMAL(12, 2) NOT NULL DEFAULT 0,
    room_number VARCHAR(20) NULL,
    bio TEXT NULL,
    avatar_url VARCHAR(500) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_doctors_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_doctors_specialty FOREIGN KEY (specialty_id) REFERENCES specialties (id),
    CONSTRAINT chk_doctors_experience CHECK (years_of_experience >= 0),
    CONSTRAINT chk_doctors_fee CHECK (consultation_fee >= 0),
    CONSTRAINT chk_doctors_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX idx_doctors_specialty_status ON doctors (specialty_id, status);

-- 4. Bảng doctor_schedules (ca làm việc của bác sĩ)
CREATE TABLE doctor_schedules (
    id BIGSERIAL PRIMARY KEY,
    doctor_id BIGINT NOT NULL,
    work_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    slot_duration_minutes INT NOT NULL DEFAULT 30,
    max_patients_per_slot INT NOT NULL DEFAULT 1,
    created_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_doctor_schedules_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT fk_doctor_schedules_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT chk_doctor_schedules_time CHECK (end_time > start_time),
    CONSTRAINT chk_doctor_schedules_duration CHECK (slot_duration_minutes > 0),
    CONSTRAINT chk_doctor_schedules_max_patients CHECK (max_patients_per_slot BETWEEN 1 AND 3)
);

CREATE INDEX idx_doctor_schedules_doctor_date ON doctor_schedules (doctor_id, work_date);

-- 5. Bảng time_slots (khung giờ khám, có @Version và UNIQUE chống double-booking)
CREATE TABLE time_slots (
    id BIGSERIAL PRIMARY KEY,
    schedule_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    slot_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    max_patients INT NOT NULL DEFAULT 1,
    booked_count INT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_time_slots_schedule FOREIGN KEY (schedule_id) REFERENCES doctor_schedules (id),
    CONSTRAINT fk_time_slots_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT uk_time_slots_doctor_date_start UNIQUE (doctor_id, slot_date, start_time),
    CONSTRAINT chk_time_slots_time CHECK (end_time > start_time),
    CONSTRAINT chk_time_slots_max_patients CHECK (max_patients BETWEEN 1 AND 3),
    CONSTRAINT chk_time_slots_booked CHECK (booked_count >= 0 AND booked_count <= max_patients),
    CONSTRAINT chk_time_slots_status CHECK (status IN ('AVAILABLE', 'FULL', 'BLOCKED'))
);

CREATE INDEX idx_time_slots_doctor_date_status ON time_slots (doctor_id, slot_date, status);
CREATE INDEX idx_time_slots_schedule ON time_slots (schedule_id);

-- 6. Bảng doctor_leaves (lịch nghỉ phép / nghỉ đột xuất của bác sĩ)
CREATE TABLE doctor_leaves (
    id BIGSERIAL PRIMARY KEY,
    doctor_id BIGINT NOT NULL,
    start_datetime TIMESTAMP NOT NULL,
    end_datetime TIMESTAMP NOT NULL,
    leave_type VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    approved_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_doctor_leaves_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT fk_doctor_leaves_approved_by FOREIGN KEY (approved_by) REFERENCES users (id),
    CONSTRAINT chk_doctor_leaves_datetime CHECK (end_datetime > start_datetime),
    CONSTRAINT chk_doctor_leaves_type CHECK (leave_type IN ('PLANNED', 'EMERGENCY')),
    CONSTRAINT chk_doctor_leaves_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);

CREATE INDEX idx_doctor_leaves_doctor_status ON doctor_leaves (doctor_id, status);

-- 7. Bảng appointments (lịch hẹn khám theo state machine 7 trạng thái)
CREATE TABLE appointments (
    id BIGSERIAL PRIMARY KEY,
    appointment_code VARCHAR(30) NOT NULL UNIQUE,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    time_slot_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    symptoms TEXT NULL,
    queue_number INT NULL,
    reschedule_count INT NOT NULL DEFAULT 0,
    requires_reschedule BOOLEAN NOT NULL DEFAULT FALSE,
    cancel_reason VARCHAR(500) NULL,
    reject_reason VARCHAR(500) NULL,
    cancelled_by BIGINT NULL,
    confirmed_by BIGINT NULL,
    confirmed_at TIMESTAMP NULL,
    checked_in_at TIMESTAMP NULL,
    completed_at TIMESTAMP NULL,
    reminder_24h_sent BOOLEAN NOT NULL DEFAULT FALSE,
    reminder_2h_sent BOOLEAN NOT NULL DEFAULT FALSE,
    ai_session_id UUID NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_appointments_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
    CONSTRAINT fk_appointments_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT fk_appointments_time_slot FOREIGN KEY (time_slot_id) REFERENCES time_slots (id),
    CONSTRAINT fk_appointments_cancelled_by FOREIGN KEY (cancelled_by) REFERENCES users (id),
    CONSTRAINT fk_appointments_confirmed_by FOREIGN KEY (confirmed_by) REFERENCES users (id),
    CONSTRAINT chk_appointments_status CHECK (
        status IN ('PENDING', 'CONFIRMED', 'REJECTED', 'CHECKED_IN', 'COMPLETED', 'CANCELLED', 'NO_SHOW')
    ),
    CONSTRAINT chk_appointments_reschedule_count CHECK (reschedule_count >= 0)
);

CREATE INDEX idx_appointments_patient_status ON appointments (patient_id, status);
CREATE INDEX idx_appointments_doctor_status ON appointments (doctor_id, status);
CREATE INDEX idx_appointments_time_slot ON appointments (time_slot_id);
CREATE INDEX idx_appointments_status_reminders ON appointments (status, reminder_24h_sent, reminder_2h_sent);

-- 8. Bảng medical_records (hồ sơ bệnh án EMR, 1-0..1 với appointments)
CREATE TABLE medical_records (
    id BIGSERIAL PRIMARY KEY,
    appointment_id BIGINT NOT NULL UNIQUE,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    visit_date DATE NOT NULL,
    chief_complaint TEXT NOT NULL,
    vital_signs TEXT NULL,
    diagnosis TEXT NOT NULL,
    icd10_code VARCHAR(20) NULL,
    lab_results TEXT NULL,
    doctor_notes TEXT NULL,
    addendum_notes TEXT NULL,
    follow_up_date DATE NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_medical_records_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id),
    CONSTRAINT fk_medical_records_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
    CONSTRAINT fk_medical_records_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id)
);

CREATE INDEX idx_medical_records_patient_date ON medical_records (patient_id, visit_date DESC);
CREATE INDEX idx_medical_records_doctor ON medical_records (doctor_id);

-- 9. Bảng prescriptions (đơn thuốc thuộc hồ sơ bệnh án)
CREATE TABLE prescriptions (
    id BIGSERIAL PRIMARY KEY,
    medical_record_id BIGINT NOT NULL,
    medicine_name VARCHAR(150) NOT NULL,
    dosage VARCHAR(100) NOT NULL,
    frequency VARCHAR(100) NOT NULL,
    duration_days INT NOT NULL,
    instructions VARCHAR(300) NULL,
    CONSTRAINT fk_prescriptions_medical_record
        FOREIGN KEY (medical_record_id) REFERENCES medical_records (id) ON DELETE CASCADE,
    CONSTRAINT chk_prescriptions_duration CHECK (duration_days BETWEEN 1 AND 180)
);

CREATE INDEX idx_prescriptions_medical_record ON prescriptions (medical_record_id);

-- 10. Bảng notifications (thông báo In-app và trạng thái gửi Email SMTP)
CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    appointment_id BIGINT NULL,
    type VARCHAR(50) NOT NULL,
    title VARCHAR(200) NOT NULL,
    message TEXT NOT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at TIMESTAMP NULL,
    email_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_notifications_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id),
    CONSTRAINT chk_notifications_email_status CHECK (email_status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED'))
);

CREATE INDEX idx_notifications_user_read ON notifications (user_id, is_read, created_at DESC);

-- 11. Bảng ai_audit_logs (nhật ký gọi Spring AI: AI 1 gợi ý chuyên khoa & AI 2 tóm tắt bệnh án)
CREATE TABLE ai_audit_logs (
    id UUID PRIMARY KEY,
    feature_type VARCHAR(30) NOT NULL,
    user_id BIGINT NOT NULL,
    appointment_id BIGINT NULL,
    model_name VARCHAR(100) NOT NULL,
    input_hash VARCHAR(64) NOT NULL,
    sanitized_input_preview VARCHAR(500) NULL,
    output_json TEXT NULL,
    status VARCHAR(30) NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    is_emergency_triggered BOOLEAN NOT NULL DEFAULT FALSE,
    prompt_tokens INT NULL,
    completion_tokens INT NULL,
    latency_ms INT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ai_audit_logs_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_ai_audit_logs_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id),
    CONSTRAINT chk_ai_audit_logs_feature CHECK (feature_type IN ('SPECIALTY_SUGGESTION', 'RECORD_SUMMARY')),
    CONSTRAINT chk_ai_audit_logs_status CHECK (
        status IN ('SUCCESS', 'FALLBACK', 'FAILED_TIMEOUT', 'FAILED_VALIDATION', 'FAILED_API')
    ),
    CONSTRAINT chk_ai_audit_logs_retry CHECK (retry_count >= 0),
    CONSTRAINT chk_ai_audit_logs_latency CHECK (latency_ms >= 0)
);

CREATE INDEX idx_ai_audit_logs_feature_created ON ai_audit_logs (feature_type, created_at DESC);
CREATE INDEX idx_ai_audit_logs_user_created ON ai_audit_logs (user_id, created_at DESC);
CREATE INDEX idx_ai_audit_logs_input_hash ON ai_audit_logs (feature_type, input_hash);

-- 12. Bảng system_audit_logs (nhật ký thao tác hệ thống / bảo mật)
CREATE TABLE system_audit_logs (
    id BIGSERIAL PRIMARY KEY,
    actor_user_id BIGINT NULL,
    action VARCHAR(100) NOT NULL,
    target_entity VARCHAR(50) NOT NULL,
    target_id VARCHAR(64) NULL,
    ip_address VARCHAR(45) NULL,
    details TEXT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_system_audit_logs_actor FOREIGN KEY (actor_user_id) REFERENCES users (id)
);

CREATE INDEX idx_system_audit_logs_actor_created ON system_audit_logs (actor_user_id, created_at DESC);
CREATE INDEX idx_system_audit_logs_entity ON system_audit_logs (target_entity, target_id);
