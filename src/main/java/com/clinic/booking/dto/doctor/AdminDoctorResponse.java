package com.clinic.booking.dto.doctor;

import com.clinic.booking.entity.DoctorStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AdminDoctorResponse(
        Long id,
        Long userId,
        String userEmail,
        String userPhone,
        String fullName,
        String title,
        Long specialtyId,
        String specialtyCode,
        String specialtyName,
        String licenseNumber,
        Integer yearsOfExperience,
        BigDecimal consultationFee,
        String roomNumber,
        String bio,
        String avatarUrl,
        DoctorStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
