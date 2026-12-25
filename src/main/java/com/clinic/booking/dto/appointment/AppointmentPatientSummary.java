package com.clinic.booking.dto.appointment;

import com.clinic.booking.entity.Gender;
import com.clinic.booking.entity.Patient;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.Period;

@Schema(description = "Thông tin tóm tắt bệnh nhân gắn với lịch khám (thông tin y tế chỉ trả cho DOCTOR/PATIENT theo BR-18)")
public record AppointmentPatientSummary(
        Long id,
        String patientCode,
        String fullName,
        String phone,
        LocalDate dateOfBirth,
        Integer age,
        Gender gender,
        String bloodType,
        String allergies,
        String chronicConditions
) {
    public static AppointmentPatientSummary from(
            Patient patient,
            boolean includeClinicalDetails,
            LocalDate today
    ) {
        if (patient == null) {
            return null;
        }
        Integer age = null;
        if (patient.getDateOfBirth() != null && today != null && !patient.getDateOfBirth().isAfter(today)) {
            age = Period.between(patient.getDateOfBirth(), today).getYears();
        }
        String bloodType = null;
        if (includeClinicalDetails) {
            bloodType = (patient.getBloodType() != null && !patient.getBloodType().isBlank())
                    ? patient.getBloodType()
                    : "UNKNOWN";
        }
        return new AppointmentPatientSummary(
                patient.getId(),
                patient.getPatientCode(),
                patient.getFullName(),
                patient.getPhone(),
                patient.getDateOfBirth(),
                age,
                patient.getGender(),
                bloodType,
                includeClinicalDetails ? patient.getAllergies() : null,
                includeClinicalDetails ? patient.getChronicConditions() : null
        );
    }
}
