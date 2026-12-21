package com.clinic.booking.service;

import com.clinic.booking.dto.appointment.AppointmentResponse;
import com.clinic.booking.dto.appointment.CreateAppointmentRequest;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.LeaveStatus;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.TimeSlotStatus;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.AppointmentRepository;
import com.clinic.booking.repository.DoctorLeaveRepository;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import jakarta.persistence.OptimisticLockException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AppointmentService {

    public static final int PATIENT_MIN_LEAD_HOURS = 2;
    public static final int MAX_BOOKING_DAYS_AHEAD = 30;
    public static final int MAX_ACTIVE_APPOINTMENTS_PER_PATIENT = 3;

    private static final Set<AppointmentStatus> ACTIVE_LIMIT_STATUSES = Set.of(
            AppointmentStatus.PENDING,
            AppointmentStatus.CONFIRMED
    );
    private static final Set<AppointmentStatus> OVERLAP_CHECK_STATUSES = Set.of(
            AppointmentStatus.PENDING,
            AppointmentStatus.CONFIRMED,
            AppointmentStatus.CHECKED_IN
    );

    private static final DateTimeFormatter CODE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Object CODE_GENERATION_LOCK = new Object();

    private final AppointmentRepository appointmentRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final DoctorLeaveRepository doctorLeaveRepository;
    private final UserRepository userRepository;
    private final AppointmentNotificationService appointmentNotificationService;
    private final SystemAuditService systemAuditService;
    private final Clock clinicClock;

    @Transactional
    public AppointmentResponse createAppointment(
            CreateAppointmentRequest request,
            Long actorUserId,
            Role actorRole,
            String clientIp
    ) {
        boolean isReceptionist = actorRole == Role.RECEPTIONIST;
        boolean isPatient = actorRole == Role.PATIENT;
        if (!isReceptionist && !isPatient) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Chỉ Bệnh nhân hoặc Lễ tân mới được phép đặt lịch khám."
            );
        }

        Patient patient = resolvePatient(request.patientId(), actorUserId, isPatient);
        Doctor doctor = resolveActiveDoctor(request.doctorId());
        TimeSlot slot = resolveSlotForDoctor(request.timeSlotId(), doctor);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDate today = now.toLocalDate();
        LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
        LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());

        validateBookingTimeWindow(slot, slotStart, slotEnd, now, today, isReceptionist);
        validateSlotAvailabilityAndDoctorLeave(slot, doctor, slotStart, slotEnd);
        validatePatientBookingConstraints(patient, slot);

        reserveSlotWithOptimisticLock(slot);

        User actorUser = userRepository.findById(actorUserId).orElse(null);
        AppointmentStatus initialStatus = isReceptionist
                ? AppointmentStatus.CONFIRMED
                : AppointmentStatus.PENDING;

        Appointment appointment = Appointment.builder()
                .appointmentCode(generateUniqueAppointmentCode(slot.getSlotDate()))
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(initialStatus)
                .symptoms(normalizeOptionalText(request.symptoms()))
                .rescheduleCount(0)
                .requiresReschedule(Boolean.FALSE)
                .confirmedBy(isReceptionist ? actorUser : null)
                .confirmedAt(isReceptionist ? now : null)
                .aiSessionId(request.aiSessionId())
                .build();

        Appointment saved;
        try {
            saved = appointmentRepository.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_ALREADY_FULL",
                    "Khung giờ này vừa có người đặt, vui lòng chọn khung giờ khác."
            );
        }

        appointmentNotificationService.notifyAppointmentCreated(saved);

        systemAuditService.record(
                actorUser,
                "APPOINTMENT_CREATED",
                "Appointment",
                String.valueOf(saved.getId()),
                clientIp,
                "code=" + saved.getAppointmentCode()
                        + ", patientId=" + patient.getId()
                        + ", doctorId=" + doctor.getId()
                        + ", timeSlotId=" + slot.getId()
                        + ", status=" + saved.getStatus()
        );

        return AppointmentResponse.from(saved);
    }

    private Patient resolvePatient(Long requestedPatientId, Long actorUserId, boolean isPatient) {
        if (isPatient) {
            Patient ownPatient = patientRepository.findByUserId(actorUserId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Không tìm thấy hồ sơ bệnh nhân gắn với tài khoản hiện tại."
                    ));
            if (requestedPatientId != null && !requestedPatientId.equals(ownPatient.getId())) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "ACCESS_DENIED",
                        "Bệnh nhân chỉ được phép đặt lịch cho chính mình."
                );
            }
            return ownPatient;
        }

        if (requestedPatientId == null) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PATIENT_ID_REQUIRED",
                    "Lễ tân đặt hộ bắt buộc phải chọn bệnh nhân (patientId)."
            );
        }
        return patientRepository.findWithUserById(requestedPatientId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy bệnh nhân với mã " + requestedPatientId
                ));
    }

    private Doctor resolveActiveDoctor(Long doctorId) {
        Doctor doctor = doctorRepository.findWithDetailsById(doctorId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy bác sĩ với mã " + doctorId
                ));

        boolean doctorActive = doctor.getStatus() == DoctorStatus.ACTIVE;
        boolean userActive = doctor.getUser() != null && doctor.getUser().getStatus() == UserStatus.ACTIVE;
        boolean specialtyActive = doctor.getSpecialty() != null && Boolean.TRUE.equals(doctor.getSpecialty().getIsActive());

        if (!doctorActive || !userActive || !specialtyActive) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DOCTOR_NOT_ACTIVE",
                    "Bác sĩ hoặc chuyên khoa hiện không hoạt động, không thể đặt lịch."
            );
        }
        return doctor;
    }

    private TimeSlot resolveSlotForDoctor(Long timeSlotId, Doctor doctor) {
        TimeSlot slot = timeSlotRepository.findById(timeSlotId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy khung giờ khám với mã " + timeSlotId
                ));

        if (!slot.getDoctor().getId().equals(doctor.getId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SLOT_DOCTOR_MISMATCH",
                    "Khung giờ khám không thuộc bác sĩ đã chọn."
            );
        }
        return slot;
    }

    private void validateBookingTimeWindow(
            TimeSlot slot,
            LocalDateTime slotStart,
            LocalDateTime slotEnd,
            LocalDateTime now,
            LocalDate today,
            boolean isReceptionist
    ) {
        if (isReceptionist) {
            if (!slotEnd.isAfter(now)) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "PAST_SLOT_NOT_ALLOWED",
                        "Không thể đặt lịch cho khung giờ đã kết thúc."
                );
            }
            return;
        }

        if (!slotStart.isAfter(now)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PAST_SLOT_NOT_ALLOWED",
                    "Không được đặt lịch khám cho khung giờ trong quá khứ."
            );
        }
        if (slotStart.isBefore(now.plusHours(PATIENT_MIN_LEAD_HOURS))) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "BOOKING_LEAD_TIME_TOO_SHORT",
                    "Bệnh nhân phải đặt lịch trước giờ bắt đầu khám tối thiểu 2 giờ."
            );
        }
        if (slot.getSlotDate().isAfter(today.plusDays(MAX_BOOKING_DAYS_AHEAD))) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "BOOKING_TOO_FAR_IN_ADVANCE",
                    "Bệnh nhân chỉ được đặt lịch khám trước tối đa 30 ngày."
            );
        }
    }

    private void validateSlotAvailabilityAndDoctorLeave(
            TimeSlot slot,
            Doctor doctor,
            LocalDateTime slotStart,
            LocalDateTime slotEnd
    ) {
        if (slot.getStatus() == TimeSlotStatus.BLOCKED) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_BLOCKED",
                    "Khung giờ này đã bị khóa, vui lòng chọn khung giờ khác."
            );
        }

        boolean hasApprovedLeave = !doctorLeaveRepository
                .findOverlappingLeaves(doctor.getId(), slotStart, slotEnd, List.of(LeaveStatus.APPROVED))
                .isEmpty();
        if (hasApprovedLeave) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "DOCTOR_ON_LEAVE",
                    "Bác sĩ có lịch nghỉ trong khung giờ này, vui lòng chọn khung giờ khác."
            );
        }

        int bookedCount = slot.getBookedCount() != null ? slot.getBookedCount() : 0;
        int maxPatients = slot.getMaxPatients() != null ? slot.getMaxPatients() : 1;
        if (slot.getStatus() != TimeSlotStatus.AVAILABLE || bookedCount >= maxPatients) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_ALREADY_FULL",
                    "Khung giờ này vừa có người đặt, vui lòng chọn khung giờ khác."
            );
        }
    }

    private void validatePatientBookingConstraints(Patient patient, TimeSlot slot) {
        long activeCount = appointmentRepository.countByPatientIdAndStatusIn(patient.getId(), ACTIVE_LIMIT_STATUSES);
        if (activeCount >= MAX_ACTIVE_APPOINTMENTS_PER_PATIENT) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "MAX_ACTIVE_APPOINTMENTS_EXCEEDED",
                    "Bệnh nhân chỉ được có tối đa 3 lịch hẹn đang hoạt động cùng lúc."
            );
        }

        boolean hasOverlap = appointmentRepository.existsPatientTimeOverlap(
                patient.getId(),
                OVERLAP_CHECK_STATUSES,
                slot.getSlotDate(),
                slot.getStartTime(),
                slot.getEndTime()
        );
        if (hasOverlap) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PATIENT_TIME_CONFLICT",
                    "Bệnh nhân đã có lịch khám khác trùng khung giờ này."
            );
        }
    }

    private void reserveSlotWithOptimisticLock(TimeSlot slot) {
        int nextBooked = slot.getBookedCount() + 1;
        slot.setBookedCount(nextBooked);
        if (nextBooked >= slot.getMaxPatients()) {
            slot.setStatus(TimeSlotStatus.FULL);
        }

        try {
            timeSlotRepository.saveAndFlush(slot);
        } catch (OptimisticLockingFailureException | OptimisticLockException | DataIntegrityViolationException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_ALREADY_FULL",
                    "Khung giờ này vừa có người đặt, vui lòng chọn khung giờ khác."
            );
        }
    }

    private String generateUniqueAppointmentCode(LocalDate slotDate) {
        String prefix = "APT-" + slotDate.format(CODE_DATE_FORMAT) + "-";
        synchronized (CODE_GENERATION_LOCK) {
            long sequence = appointmentRepository.countByAppointmentCodeStartingWith(prefix) + 1;
            for (int attempt = 0; attempt < 20; attempt++) {
                String candidate = prefix + String.format("%04d", sequence + attempt);
                if (!appointmentRepository.existsByAppointmentCode(candidate)) {
                    return candidate;
                }
            }
            for (int attempt = 0; attempt < 20; attempt++) {
                int randomSuffix = 1000 + SECURE_RANDOM.nextInt(9000);
                String candidate = prefix + randomSuffix;
                if (!appointmentRepository.existsByAppointmentCode(candidate)) {
                    return candidate;
                }
            }
            return prefix + (System.currentTimeMillis() % 10000);
        }
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
