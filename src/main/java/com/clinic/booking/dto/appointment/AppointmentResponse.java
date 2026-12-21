package com.clinic.booking.dto.appointment;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.TimeSlot;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

@Schema(description = "Thông tin lịch hẹn khám")
public record AppointmentResponse(
        Long id,
        String appointmentCode,
        AppointmentStatus status,
        Long patientId,
        String patientCode,
        String patientName,
        Long doctorId,
        String doctorName,
        Long specialtyId,
        String specialtyName,
        String roomNumber,
        BigDecimal consultationFee,
        Long timeSlotId,
        LocalDate slotDate,
        LocalTime startTime,
        LocalTime endTime,
        String symptoms,
        Integer rescheduleCount,
        Boolean requiresReschedule,
        UUID aiSessionId,
        Long confirmedBy,
        LocalDateTime confirmedAt,
        LocalDateTime createdAt
) {

    public static AppointmentResponse from(Appointment appointment) {
        Patient patient = appointment.getPatient();
        Doctor doctor = appointment.getDoctor();
        TimeSlot slot = appointment.getTimeSlot();

        String title = doctor.getTitle() != null ? doctor.getTitle().trim() : "";
        String fullName = doctor.getUser() != null ? doctor.getUser().getFullName() : "";
        String doctorDisplayName = title.isEmpty() ? fullName : title + " " + fullName;

        return new AppointmentResponse(
                appointment.getId(),
                appointment.getAppointmentCode(),
                appointment.getStatus(),
                patient.getId(),
                patient.getPatientCode(),
                patient.getFullName(),
                doctor.getId(),
                doctorDisplayName,
                doctor.getSpecialty().getId(),
                doctor.getSpecialty().getName(),
                doctor.getRoomNumber(),
                doctor.getConsultationFee(),
                slot.getId(),
                slot.getSlotDate(),
                slot.getStartTime(),
                slot.getEndTime(),
                appointment.getSymptoms(),
                appointment.getRescheduleCount(),
                appointment.getRequiresReschedule(),
                appointment.getAiSessionId(),
                appointment.getConfirmedBy() != null ? appointment.getConfirmedBy().getId() : null,
                appointment.getConfirmedAt(),
                appointment.getCreatedAt()
        );
    }
}
