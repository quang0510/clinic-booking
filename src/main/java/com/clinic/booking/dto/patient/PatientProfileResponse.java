package com.clinic.booking.dto.patient;

import com.clinic.booking.entity.Gender;
import com.clinic.booking.entity.Patient;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record PatientProfileResponse(
        Long id,
        String patientCode,
        String fullName,
        String email,
        String phone,
        LocalDate dateOfBirth,
        Gender gender,
        String address,
        String bloodType,
        String allergies,
        String chronicConditions,
        String emergencyContactName,
        String emergencyContactPhone,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static PatientProfileResponse from(Patient patient) {
        return new PatientProfileResponse(
                patient.getId(),
                patient.getPatientCode(),
                patient.getFullName(),
                patient.getUser() != null ? patient.getUser().getEmail() : null,
                patient.getPhone(),
                patient.getDateOfBirth(),
                patient.getGender(),
                patient.getAddress(),
                patient.getBloodType(),
                patient.getAllergies(),
                patient.getChronicConditions(),
                patient.getEmergencyContactName(),
                patient.getEmergencyContactPhone(),
                patient.getCreatedAt(),
                patient.getUpdatedAt()
        );
    }
}
