package com.clinic.booking.dto.doctor;

import com.clinic.booking.entity.DoctorStatus;

import java.math.BigDecimal;

public record DoctorSummaryResponse(
        Long id,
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
        DoctorStatus status,
        String avatarUrl,
        long availableSlotsCount
) {
}
