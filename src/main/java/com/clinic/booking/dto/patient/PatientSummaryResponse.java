package com.clinic.booking.dto.patient;

import com.clinic.booking.entity.Gender;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * DTO thông tin hành chính của bệnh nhân dùng cho tra cứu danh sách & tạo khách walk-in (FR-PAT-02).
 * Tuyệt đối không chứa chi tiết chẩn đoán hoặc đơn thuốc (tuân thủ BR-18).
 */
public record PatientSummaryResponse(
        Long id,
        Long userId,
        String patientCode,
        String fullName,
        String phone,
        String email,
        LocalDate dateOfBirth,
        Gender gender,
        String address,
        String emergencyContactName,
        String emergencyContactPhone,
        UserStatus accountStatus,
        @JsonProperty("isWalkIn") boolean isWalkIn,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static PatientSummaryResponse from(Patient patient) {
        User user = patient.getUser();
        return new PatientSummaryResponse(
                patient.getId(),
                user != null ? user.getId() : null,
                patient.getPatientCode(),
                patient.getFullName(),
                patient.getPhone(),
                user != null ? user.getEmail() : null,
                patient.getDateOfBirth(),
                patient.getGender(),
                patient.getAddress(),
                patient.getEmergencyContactName(),
                patient.getEmergencyContactPhone(),
                user != null ? user.getStatus() : null,
                user == null,
                patient.getCreatedAt(),
                patient.getUpdatedAt()
        );
    }
}
