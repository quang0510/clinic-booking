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
        String patientPhone,
        Long doctorId,
        String doctorTitle,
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
        Integer queueNumber,
        Integer rescheduleCount,
        Boolean requiresReschedule,
        boolean canCancel,
        boolean canReschedule,
        String actionBlockedReason,
        String cancelReason,
        String rejectReason,
        Long cancelledBy,
        LocalDateTime cancelledAt,
        UUID aiSessionId,
        Long confirmedBy,
        LocalDateTime confirmedAt,
        LocalDateTime checkedInAt,
        LocalDateTime completedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Boolean isWalkIn,
        Boolean hasMedicalRecord,
        Boolean isLockedAfter24h,
        AppointmentPatientSummary patient
) {

    public static AppointmentResponse from(Appointment appointment) {
        return from(appointment, false, false, null, false, false, false, null);
    }

    public static AppointmentResponse from(
            Appointment appointment,
            boolean canCancel,
            boolean canReschedule,
            String actionBlockedReason
    ) {
        return from(appointment, canCancel, canReschedule, actionBlockedReason, false, false, false, null);
    }

    public static AppointmentResponse from(
            Appointment appointment,
            boolean canCancel,
            boolean canReschedule,
            String actionBlockedReason,
            boolean hasMedicalRecord,
            boolean isLockedAfter24h,
            boolean includeClinicalPatientDetails,
            LocalDate today
    ) {
        Patient patient = appointment.getPatient();
        Doctor doctor = appointment.getDoctor();
        TimeSlot slot = appointment.getTimeSlot();

        String title = doctor.getTitle() != null ? doctor.getTitle().trim() : "";
        String fullName = doctor.getUser() != null ? doctor.getUser().getFullName() : "";
        String doctorDisplayName = title.isEmpty() ? fullName : title + " " + fullName;
        boolean walkIn = patient != null && patient.getUser() == null;

        return new AppointmentResponse(
                appointment.getId(),
                appointment.getAppointmentCode(),
                appointment.getStatus(),
                patient.getId(),
                patient.getPatientCode(),
                patient.getFullName(),
                patient.getPhone(),
                doctor.getId(),
                title.isEmpty() ? null : title,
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
                appointment.getQueueNumber(),
                appointment.getRescheduleCount(),
                appointment.getRequiresReschedule(),
                canCancel,
                canReschedule,
                actionBlockedReason,
                appointment.getCancelReason(),
                appointment.getRejectReason(),
                appointment.getCancelledBy() != null ? appointment.getCancelledBy().getId() : null,
                appointment.getCancelledAt(),
                appointment.getAiSessionId(),
                appointment.getConfirmedBy() != null ? appointment.getConfirmedBy().getId() : null,
                appointment.getConfirmedAt(),
                appointment.getCheckedInAt(),
                appointment.getCompletedAt(),
                appointment.getCreatedAt(),
                appointment.getUpdatedAt(),
                walkIn,
                hasMedicalRecord,
                isLockedAfter24h,
                AppointmentPatientSummary.from(patient, includeClinicalPatientDetails, today)
        );
    }
}
