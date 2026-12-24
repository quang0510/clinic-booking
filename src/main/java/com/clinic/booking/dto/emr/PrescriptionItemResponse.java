package com.clinic.booking.dto.emr;

public record PrescriptionItemResponse(
        Long id,
        String medicineName,
        String dosage,
        String frequency,
        Integer durationDays,
        String instructions
) {
}
