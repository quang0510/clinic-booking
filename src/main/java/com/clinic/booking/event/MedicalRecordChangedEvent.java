package com.clinic.booking.event;

/**
 * Sự kiện phát ra khi hồ sơ bệnh án được tạo mới, cập nhật hoặc thêm ghi chú bổ sung (Addendum).
 * Dùng để vô hiệu hóa (invalidate) cache tóm tắt bệnh án AI (FR-AI2-01) cho bệnh nhân tương ứng.
 */
public record MedicalRecordChangedEvent(
        Long medicalRecordId,
        Long appointmentId,
        Long patientId,
        Long doctorId,
        String changeType
) {
}
