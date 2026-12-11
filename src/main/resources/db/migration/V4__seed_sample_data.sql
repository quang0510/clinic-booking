-- ============================================================================
-- V4__seed_sample_data.sql
-- Dữ liệu mẫu phục vụ phát triển & kiểm thử Hệ thống Đặt lịch phòng khám (CABS)
-- Mật khẩu mặc định của tất cả tài khoản mẫu: Clinic@123 (BCrypt cost 10)
-- ============================================================================

-- 1. Tài khoản mẫu cho 4 vai trò (ADMIN, RECEPTIONIST, DOCTOR, PATIENT)
INSERT INTO users (email, password_hash, full_name, phone, role, status) VALUES
('admin@clinic.local', '$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu', 'Quản trị viên Hệ thống', '0901000001', 'ADMIN', 'ACTIVE'),
('reception@clinic.local', '$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu', 'Lê Thị Mai', '0901000002', 'RECEPTIONIST', 'ACTIVE'),
('bs.nguyenvanan@clinic.local', '$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu', 'Nguyễn Văn An', '0902000001', 'DOCTOR', 'ACTIVE'),
('bs.tranthibinh@clinic.local', '$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu', 'Trần Thị Bình', '0902000002', 'DOCTOR', 'ACTIVE'),
('bs.leminhcuong@clinic.local', '$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu', 'Lê Minh Cường', '0902000003', 'DOCTOR', 'ACTIVE'),
('bs.phamthudung@clinic.local', '$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu', 'Phạm Thu Dung', '0902000004', 'DOCTOR', 'ACTIVE'),
('patient1@clinic.local', '$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu', 'Nguyễn Minh Khôi', '0913000001', 'PATIENT', 'ACTIVE'),
('patient2@clinic.local', '$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu', 'Trần Ngọc Linh', '0913000002', 'PATIENT', 'ACTIVE');

-- 2. Hồ sơ bệnh nhân mẫu (2 bệnh nhân có tài khoản + 1 khách walk-in)
INSERT INTO patients (
    user_id, patient_code, full_name, phone, date_of_birth, gender, address,
    blood_type, allergies, chronic_conditions, emergency_contact_name, emergency_contact_phone
) VALUES
(
    (SELECT id FROM users WHERE email = 'patient1@clinic.local'),
    'PAT-20261201-0001', 'Nguyễn Minh Khôi', '0913000001', DATE '1988-05-14', 'MALE',
    '120 Nguyễn Trãi, Thanh Xuân, Hà Nội', 'O+',
    'Dị ứng Penicillin (phát ban), dị ứng hải sản vỏ cứng',
    'Tăng huyết áp độ 1 (đang theo dõi định kỳ)',
    'Nguyễn Thị Lan', '0913000099'
),
(
    (SELECT id FROM users WHERE email = 'patient2@clinic.local'),
    'PAT-20261201-0002', 'Trần Ngọc Linh', '0913000002', DATE '1996-11-22', 'FEMALE',
    '45 Cầu Giấy, Cầu Giấy, Hà Nội', 'A+',
    'Không ghi nhận dị ứng thuốc',
    'Viêm mũi dị ứng theo mùa',
    'Trần Văn Hùng', '0913000088'
),
(
    NULL,
    'PAT-20261201-0003', 'Phạm Quốc Bảo', '0913000003', DATE '1979-03-08', 'MALE',
    '88 Giải Phóng, Hai Bà Trưng, Hà Nội', 'UNKNOWN',
    NULL,
    'Đái tháo đường type 2',
    'Phạm Thị Hoa', '0913000077'
);

-- 3. Hồ sơ bác sĩ mẫu (liên kết chuyên khoa đã seed ở V2)
INSERT INTO doctors (
    user_id, specialty_id, title, license_number, years_of_experience,
    consultation_fee, room_number, bio, status
) VALUES
(
    (SELECT id FROM users WHERE email = 'bs.nguyenvanan@clinic.local'),
    (SELECT id FROM specialties WHERE code = 'INTERNAL_MEDICINE'),
    'BS.CKII', 'CCHN-HN-00101', 15, 250000.00, 'P.101',
    'Chuyên gia Nội Tổng quát, khám sức khỏe định kỳ và quản lý bệnh lý mạn tính.', 'ACTIVE'
),
(
    (SELECT id FROM users WHERE email = 'bs.tranthibinh@clinic.local'),
    (SELECT id FROM specialties WHERE code = 'CARDIOLOGY'),
    'ThS.BS', 'CCHN-HN-00102', 12, 350000.00, 'P.201',
    'Chuyên sâu Nội Tim mạch: tăng huyết áp, rối loạn nhịp tim và bệnh lý mạch vành.', 'ACTIVE'
),
(
    (SELECT id FROM users WHERE email = 'bs.leminhcuong@clinic.local'),
    (SELECT id FROM specialties WHERE code = 'ENT'),
    'BS.CKI', 'CCHN-HN-00103', 9, 280000.00, 'P.105',
    'Khám và điều trị viêm xoang, viêm họng mạn tính và bệnh lý Tai Mũi Họng.', 'ACTIVE'
),
(
    (SELECT id FROM users WHERE email = 'bs.phamthudung@clinic.local'),
    (SELECT id FROM specialties WHERE code = 'DERMATOLOGY'),
    'BS.CKI', 'CCHN-HN-00104', 8, 300000.00, 'P.204',
    'Điều trị viêm da cơ địa, dị ứng da, mụn trứng cá và bệnh lý da liễu.', 'ACTIVE'
);

-- 4. Ca làm việc mẫu (1 ca quá khứ đã khám + 2 ca sắp tới ngày 15/12/2026)
INSERT INTO doctor_schedules (
    doctor_id, work_date, start_time, end_time, slot_duration_minutes, max_patients_per_slot, created_by
) VALUES
(
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-05', TIME '08:00:00', TIME '09:00:00', 30, 1,
    (SELECT id FROM users WHERE email = 'admin@clinic.local')
),
(
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-15', TIME '08:00:00', TIME '10:00:00', 30, 1,
    (SELECT id FROM users WHERE email = 'admin@clinic.local')
),
(
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102'),
    DATE '2026-12-15', TIME '08:00:00', TIME '10:00:00', 30, 1,
    (SELECT id FROM users WHERE email = 'admin@clinic.local')
);

-- 5. Khung giờ khám mẫu (TimeSlot 30 phút)
INSERT INTO time_slots (
    schedule_id, doctor_id, slot_date, start_time, end_time, max_patients, booked_count, status, version
) VALUES
-- Ca quá khứ 05/12/2026 - BS Nguyễn Văn An
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101') AND work_date = DATE '2026-12-05'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-05', TIME '08:00:00', TIME '08:30:00', 1, 1, 'FULL', 1
),
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101') AND work_date = DATE '2026-12-05'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-05', TIME '08:30:00', TIME '09:00:00', 1, 0, 'AVAILABLE', 0
),
-- Ca sắp tới 15/12/2026 - BS Nguyễn Văn An
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101') AND work_date = DATE '2026-12-15'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-15', TIME '08:00:00', TIME '08:30:00', 1, 0, 'AVAILABLE', 0
),
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101') AND work_date = DATE '2026-12-15'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-15', TIME '08:30:00', TIME '09:00:00', 1, 0, 'AVAILABLE', 0
),
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101') AND work_date = DATE '2026-12-15'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-15', TIME '09:00:00', TIME '09:30:00', 1, 0, 'AVAILABLE', 0
),
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101') AND work_date = DATE '2026-12-15'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-15', TIME '09:30:00', TIME '10:00:00', 1, 0, 'AVAILABLE', 0
),
-- Ca sắp tới 15/12/2026 - BS Trần Thị Bình (Tim mạch)
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102') AND work_date = DATE '2026-12-15'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102'),
    DATE '2026-12-15', TIME '08:00:00', TIME '08:30:00', 1, 1, 'FULL', 1
),
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102') AND work_date = DATE '2026-12-15'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102'),
    DATE '2026-12-15', TIME '08:30:00', TIME '09:00:00', 1, 0, 'AVAILABLE', 0
),
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102') AND work_date = DATE '2026-12-15'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102'),
    DATE '2026-12-15', TIME '09:00:00', TIME '09:30:00', 1, 0, 'AVAILABLE', 0
),
(
    (SELECT id FROM doctor_schedules WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102') AND work_date = DATE '2026-12-15'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102'),
    DATE '2026-12-15', TIME '09:30:00', TIME '10:00:00', 1, 0, 'AVAILABLE', 0
);

-- 6. Lịch hẹn mẫu (1 COMPLETED đã có bệnh án + 1 CONFIRMED sắp tới)
INSERT INTO appointments (
    appointment_code, patient_id, doctor_id, time_slot_id, status, symptoms,
    queue_number, confirmed_by, confirmed_at, checked_in_at, completed_at
) VALUES
(
    'APT-20261205-0001',
    (SELECT id FROM patients WHERE patient_code = 'PAT-20261201-0001'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    (SELECT id FROM time_slots WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101') AND slot_date = DATE '2026-12-05' AND start_time = TIME '08:00:00'),
    'COMPLETED',
    'Đau đầu âm ỉ buổi sáng, huyết áp đo tại nhà 145/90 mmHg',
    1,
    (SELECT id FROM users WHERE email = 'reception@clinic.local'),
    TIMESTAMP '2026-12-04 15:00:00',
    TIMESTAMP '2026-12-05 07:50:00',
    TIMESTAMP '2026-12-05 08:25:00'
),
(
    'APT-20261215-0001',
    (SELECT id FROM patients WHERE patient_code = 'PAT-20261201-0002'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102'),
    (SELECT id FROM time_slots WHERE doctor_id = (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00102') AND slot_date = DATE '2026-12-15' AND start_time = TIME '08:00:00'),
    'CONFIRMED',
    'Hồi hộp đánh trống ngực khi làm việc căng thẳng, cần kiểm tra tim mạch',
    NULL,
    (SELECT id FROM users WHERE email = 'reception@clinic.local'),
    TIMESTAMP '2026-12-10 09:00:00',
    NULL,
    NULL
);

-- 7. Hồ sơ bệnh án mẫu & Đơn thuốc (cho lịch khám COMPLETED APT-20261205-0001)
INSERT INTO medical_records (
    appointment_id, patient_id, doctor_id, visit_date, chief_complaint,
    vital_signs, diagnosis, icd10_code, lab_results, doctor_notes, follow_up_date
) VALUES
(
    (SELECT id FROM appointments WHERE appointment_code = 'APT-20261205-0001'),
    (SELECT id FROM patients WHERE patient_code = 'PAT-20261201-0001'),
    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
    DATE '2026-12-05',
    'Đau đầu nhẹ buổi sáng, tăng huyết áp nhẹ',
    '{"bp":"142/88 mmHg","hr":78,"temp":36.6,"spo2":98}',
    'Tăng huyết áp vô căn độ 1',
    'I10',
    'Điện tâm đồ nhịp xoang đều; đường huyết đói 5.4 mmol/L',
    'Theo dõi huyết áp sáng/tối hàng ngày, giảm muối dưới 5g/ngày, tái khám sau 4 tuần.',
    DATE '2027-01-02'
);

INSERT INTO prescriptions (
    medical_record_id, medicine_name, dosage, frequency, duration_days, instructions
) VALUES
(
    (SELECT id FROM medical_records WHERE appointment_id = (SELECT id FROM appointments WHERE appointment_code = 'APT-20261205-0001')),
    'Amlodipine 5mg', '1 viên (5mg)', '1 lần/ngày (buổi sáng)', 30, 'Uống sau ăn sáng, không tự ý ngưng thuốc'
),
(
    (SELECT id FROM medical_records WHERE appointment_id = (SELECT id FROM appointments WHERE appointment_code = 'APT-20261205-0001')),
    'Paracetamol 500mg', '1 viên (500mg)', 'Khi đau đầu (cách nhau >= 6 giờ)', 5, 'Tối đa 4 viên/ngày, uống sau ăn'
);

-- 8. Thông báo mẫu
INSERT INTO notifications (
    user_id, appointment_id, type, title, message, is_read, email_status
) VALUES
(
    (SELECT id FROM users WHERE email = 'patient2@clinic.local'),
    (SELECT id FROM appointments WHERE appointment_code = 'APT-20261215-0001'),
    'APPOINTMENT_CONFIRMED',
    'Lịch khám APT-20261215-0001 đã được xác nhận',
    'Lịch khám với ThS.BS Trần Thị Bình vào 08:00 ngày 15/12/2026 (Phòng P.201) đã được xác nhận. Vui lòng có mặt trước 15 phút.',
    FALSE,
    'SENT'
);
