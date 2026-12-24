package com.clinic.booking.dto.emr;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record MedicalRecordResponse(
        Long id,
        Long appointmentId,
        String appointmentCode,
        Long patientId,
        Long doctorId,
        String doctorName,
        String specialtyName,
        LocalDate visitDate,
        String chiefComplaint,
        String vitalSigns,
        String diagnosis,
        String icd10Code,
        String labResults,
        String doctorNotes,
        String addendumNotes,
        LocalDate followUpDate,
        boolean isLockedAfter24h,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<PrescriptionItemResponse> prescriptions
) {
}
