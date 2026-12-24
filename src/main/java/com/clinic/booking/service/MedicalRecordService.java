package com.clinic.booking.service;

import com.clinic.booking.dto.emr.AppendAddendumRequest;
import com.clinic.booking.dto.emr.MedicalRecordResponse;
import com.clinic.booking.dto.emr.PrescriptionItemRequest;
import com.clinic.booking.dto.emr.PrescriptionItemResponse;
import com.clinic.booking.dto.emr.SaveMedicalRecordRequest;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.MedicalRecord;
import com.clinic.booking.entity.Prescription;
import com.clinic.booking.event.MedicalRecordChangedEvent;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.AppointmentRepository;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.PrescriptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MedicalRecordService {

    public static final long EDIT_LOCK_HOURS = 24L;
    private static final DateTimeFormatter ADDENDUM_TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final MedicalRecordRepository medicalRecordRepository;
    private final PrescriptionRepository prescriptionRepository;
    private final AppointmentRepository appointmentRepository;
    private final DoctorRepository doctorRepository;
    private final SystemAuditService systemAuditService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clinicClock;

    @Transactional
    public MedicalRecordResponse createMedicalRecord(
            Long appointmentId,
            SaveMedicalRecordRequest request,
            Long actorUserId,
            String ipAddress
    ) {
        LocalDateTime now = LocalDateTime.now(clinicClock);
        Doctor currentDoctor = resolveDoctorByUserId(actorUserId);
        Appointment appointment = resolveAppointment(appointmentId);

        validateDoctorOwnership(appointment, currentDoctor);
        validateAppointmentStatusForEmr(appointment);
        validateWithin24HourEditWindow(appointment, now);

        if (medicalRecordRepository.existsByAppointmentId(appointmentId)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "MEDICAL_RECORD_ALREADY_EXISTS",
                    "Lịch khám này đã có hồ sơ bệnh án. Vui lòng sử dụng thao tác cập nhật (PUT)."
            );
        }

        LocalDate visitDate = appointment.getTimeSlot().getSlotDate();
        validateFollowUpDate(request.followUpDate(), visitDate);

        String chiefComplaint = normalizeRequired(request.chiefComplaint(), 5, 2000, "Triệu chứng lâm sàng");
        String diagnosis = normalizeRequired(request.diagnosis(), 3, 1000, "Chẩn đoán");

        MedicalRecord record = MedicalRecord.builder()
                .appointment(appointment)
                .patient(appointment.getPatient())
                .doctor(currentDoctor)
                .visitDate(visitDate)
                .chiefComplaint(chiefComplaint)
                .vitalSigns(normalizeOptional(request.vitalSigns()))
                .diagnosis(diagnosis)
                .icd10Code(normalizeOptional(request.icd10Code()))
                .labResults(normalizeOptional(request.labResults()))
                .doctorNotes(normalizeOptional(request.doctorNotes()))
                .followUpDate(request.followUpDate())
                .createdAt(now)
                .updatedAt(now)
                .build();

        MedicalRecord savedRecord = medicalRecordRepository.save(record);
        List<Prescription> savedPrescriptions = savePrescriptions(savedRecord, request.prescriptions());

        eventPublisher.publishEvent(new MedicalRecordChangedEvent(
                savedRecord.getId(),
                appointment.getId(),
                appointment.getPatient().getId(),
                currentDoctor.getId(),
                "CREATED"
        ));

        systemAuditService.record(
                currentDoctor.getUser(),
                "CREATE_MEDICAL_RECORD",
                "MEDICAL_RECORD",
                String.valueOf(savedRecord.getId()),
                ipAddress,
                "appointmentCode=" + appointment.getAppointmentCode()
                        + ", prescriptionsCount=" + savedPrescriptions.size()
        );

        return toResponse(savedRecord, appointment, savedPrescriptions, now);
    }

    @Transactional
    public MedicalRecordResponse updateMedicalRecord(
            Long appointmentId,
            SaveMedicalRecordRequest request,
            Long actorUserId,
            String ipAddress
    ) {
        LocalDateTime now = LocalDateTime.now(clinicClock);
        Doctor currentDoctor = resolveDoctorByUserId(actorUserId);
        Appointment appointment = resolveAppointment(appointmentId);

        validateDoctorOwnership(appointment, currentDoctor);
        validateAppointmentStatusForEmr(appointment);

        MedicalRecord record = medicalRecordRepository.findByAppointmentId(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Chưa tồn tại hồ sơ bệnh án cho lịch khám #" + appointmentId + "."
                ));

        validateWithin24HourEditWindow(appointment, now);
        validateFollowUpDate(request.followUpDate(), record.getVisitDate());

        record.setChiefComplaint(normalizeRequired(request.chiefComplaint(), 5, 2000, "Triệu chứng lâm sàng"));
        record.setVitalSigns(normalizeOptional(request.vitalSigns()));
        record.setDiagnosis(normalizeRequired(request.diagnosis(), 3, 1000, "Chẩn đoán"));
        record.setIcd10Code(normalizeOptional(request.icd10Code()));
        record.setLabResults(normalizeOptional(request.labResults()));
        record.setDoctorNotes(normalizeOptional(request.doctorNotes()));
        record.setFollowUpDate(request.followUpDate());
        record.setUpdatedAt(now);

        MedicalRecord savedRecord = medicalRecordRepository.save(record);

        prescriptionRepository.deleteByMedicalRecordId(savedRecord.getId());
        prescriptionRepository.flush();
        List<Prescription> savedPrescriptions = savePrescriptions(savedRecord, request.prescriptions());

        eventPublisher.publishEvent(new MedicalRecordChangedEvent(
                savedRecord.getId(),
                appointment.getId(),
                appointment.getPatient().getId(),
                currentDoctor.getId(),
                "UPDATED"
        ));

        systemAuditService.record(
                currentDoctor.getUser(),
                "UPDATE_MEDICAL_RECORD",
                "MEDICAL_RECORD",
                String.valueOf(savedRecord.getId()),
                ipAddress,
                "appointmentCode=" + appointment.getAppointmentCode()
                        + ", prescriptionsCount=" + savedPrescriptions.size()
        );

        return toResponse(savedRecord, appointment, savedPrescriptions, now);
    }

    @Transactional
    public MedicalRecordResponse appendAddendum(
            Long appointmentId,
            AppendAddendumRequest request,
            Long actorUserId,
            String ipAddress
    ) {
        LocalDateTime now = LocalDateTime.now(clinicClock);
        Doctor currentDoctor = resolveDoctorByUserId(actorUserId);
        Appointment appointment = resolveAppointment(appointmentId);

        validateDoctorOwnership(appointment, currentDoctor);
        validateAppointmentStatusForEmr(appointment);

        MedicalRecord record = medicalRecordRepository.findByAppointmentId(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Chưa tồn tại hồ sơ bệnh án cho lịch khám #" + appointmentId + "."
                ));

        String trimmedNote = normalizeRequired(request.addendumNotes(), 5, 2000, "Ghi chú bổ sung (Addendum)");
        String timestampedEntry = "[" + now.format(ADDENDUM_TIME_FORMAT) + "] " + trimmedNote;

        String existingAddendum = record.getAddendumNotes();
        if (existingAddendum == null || existingAddendum.isBlank()) {
            record.setAddendumNotes(timestampedEntry);
        } else {
            record.setAddendumNotes(existingAddendum + "\n" + timestampedEntry);
        }
        record.setUpdatedAt(now);

        MedicalRecord savedRecord = medicalRecordRepository.save(record);
        List<Prescription> prescriptions = prescriptionRepository.findByMedicalRecordIdOrderByIdAsc(savedRecord.getId());

        eventPublisher.publishEvent(new MedicalRecordChangedEvent(
                savedRecord.getId(),
                appointment.getId(),
                appointment.getPatient().getId(),
                currentDoctor.getId(),
                "ADDENDUM_APPENDED"
        ));

        systemAuditService.record(
                currentDoctor.getUser(),
                "APPEND_MEDICAL_RECORD_ADDENDUM",
                "MEDICAL_RECORD",
                String.valueOf(savedRecord.getId()),
                ipAddress,
                "appointmentCode=" + appointment.getAppointmentCode()
        );

        return toResponse(savedRecord, appointment, prescriptions, now);
    }

    public boolean isLockedAfter24Hours(Appointment appointment, LocalDateTime now) {
        return appointment.getStatus() == AppointmentStatus.COMPLETED
                && appointment.getCompletedAt() != null
                && now.isAfter(appointment.getCompletedAt().plusHours(EDIT_LOCK_HOURS));
    }

    private Doctor resolveDoctorByUserId(Long actorUserId) {
        return doctorRepository.findWithDetailsByUserId(actorUserId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "DOCTOR_PROFILE_NOT_FOUND",
                        "Tài khoản hiện tại không gắn với hồ sơ bác sĩ hợp lệ."
                ));
    }

    private Appointment resolveAppointment(Long appointmentId) {
        return appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám #" + appointmentId + "."
                ));
    }

    private void validateDoctorOwnership(Appointment appointment, Doctor currentDoctor) {
        if (!appointment.getDoctor().getId().equals(currentDoctor.getId())) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_APPOINTMENT_ACCESS",
                    "Chỉ bác sĩ được phân công buổi khám mới có quyền tạo hoặc chỉnh sửa hồ sơ bệnh án."
            );
        }
    }

    private void validateAppointmentStatusForEmr(Appointment appointment) {
        AppointmentStatus status = appointment.getStatus();
        if (status != AppointmentStatus.CHECKED_IN && status != AppointmentStatus.COMPLETED) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_APPOINTMENT_STATUS",
                    "Chỉ được phép tạo hoặc cập nhật hồ sơ bệnh án khi lịch khám đang ở trạng thái CHECKED_IN hoặc COMPLETED."
            );
        }
    }

    private void validateWithin24HourEditWindow(Appointment appointment, LocalDateTime now) {
        if (isLockedAfter24Hours(appointment, now)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "MEDICAL_RECORD_LOCKED_AFTER_24H",
                    "Hồ sơ bệnh án đã bị khóa chỉnh sửa sau 24 giờ kể từ khi hoàn thành buổi khám. Vui lòng sử dụng chức năng Ghi chú bổ sung (Addendum)."
            );
        }
    }

    private void validateFollowUpDate(LocalDate followUpDate, LocalDate visitDate) {
        if (followUpDate != null && !followUpDate.isAfter(visitDate)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FOLLOW_UP_DATE",
                    "Ngày hẹn tái khám phải sau ngày khám (" + visitDate + ")."
            );
        }
    }

    private List<Prescription> savePrescriptions(MedicalRecord record, List<PrescriptionItemRequest> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<Prescription> entities = items.stream()
                .map(item -> Prescription.builder()
                        .medicalRecord(record)
                        .medicineName(normalizeRequired(item.medicineName(), 2, 150, "Tên thuốc"))
                        .dosage(normalizeRequired(item.dosage(), 1, 100, "Liều dùng"))
                        .frequency(normalizeRequired(item.frequency(), 1, 100, "Tần suất sử dụng"))
                        .durationDays(item.durationDays())
                        .instructions(normalizeOptional(item.instructions()))
                        .build())
                .toList();
        return prescriptionRepository.saveAll(entities);
    }

    private String normalizeRequired(String value, int minLen, int maxLen, String fieldLabel) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    fieldLabel + " không được để trống."
            );
        }
        String trimmed = value.trim();
        if (trimmed.length() < minLen || trimmed.length() > maxLen) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    fieldLabel + " phải từ " + minLen + " đến " + maxLen + " ký tự."
            );
        }
        return trimmed;
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private MedicalRecordResponse toResponse(
            MedicalRecord record,
            Appointment appointment,
            List<Prescription> prescriptions,
            LocalDateTime now
    ) {
        Doctor doctor = appointment.getDoctor();
        String doctorName = doctor.getUser() != null ? doctor.getUser().getFullName() : "";
        String specialtyName = doctor.getSpecialty() != null ? doctor.getSpecialty().getName() : "";

        List<PrescriptionItemResponse> prescriptionResponses = prescriptions.stream()
                .map(p -> new PrescriptionItemResponse(
                        p.getId(),
                        p.getMedicineName(),
                        p.getDosage(),
                        p.getFrequency(),
                        p.getDurationDays(),
                        p.getInstructions()
                ))
                .toList();

        return new MedicalRecordResponse(
                record.getId(),
                appointment.getId(),
                appointment.getAppointmentCode(),
                appointment.getPatient().getId(),
                doctor.getId(),
                doctorName,
                specialtyName,
                record.getVisitDate(),
                record.getChiefComplaint(),
                record.getVitalSigns(),
                record.getDiagnosis(),
                record.getIcd10Code(),
                record.getLabResults(),
                record.getDoctorNotes(),
                record.getAddendumNotes(),
                record.getFollowUpDate(),
                isLockedAfter24Hours(appointment, now),
                record.getCreatedAt(),
                record.getUpdatedAt(),
                prescriptionResponses
        );
    }
}
