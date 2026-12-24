package com.clinic.booking.service;

import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.appointment.AppointmentResponse;
import com.clinic.booking.dto.appointment.CancelAppointmentRequest;
import com.clinic.booking.dto.appointment.CheckInAppointmentRequest;
import com.clinic.booking.dto.appointment.CompleteAppointmentRequest;
import com.clinic.booking.dto.appointment.CreateAppointmentRequest;
import com.clinic.booking.dto.appointment.MarkNoShowRequest;
import com.clinic.booking.dto.appointment.RejectAppointmentRequest;
import com.clinic.booking.dto.appointment.RescheduleAppointmentRequest;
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
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AppointmentService {

    public static final int PATIENT_MIN_LEAD_HOURS = 2;
    public static final int MAX_BOOKING_DAYS_AHEAD = 30;
    public static final int MAX_ACTIVE_APPOINTMENTS_PER_PATIENT = 3;
    public static final int PATIENT_MIN_CANCEL_HOURS = 4;
    public static final int MAX_RESCHEDULE_COUNT = 2;
    public static final int MAX_PAGE_SIZE = 100;
    public static final int CHECK_IN_EARLY_WINDOW_MINUTES = 60;
    public static final int CHECK_IN_GRACE_MINUTES = 15;
    public static final int CHECK_IN_LATE_OVERRIDE_MAX_MINUTES = 30;
    public static final int NO_SHOW_MANUAL_DELAY_MINUTES = 15;
    public static final int NO_SHOW_AUTO_DELAY_MINUTES = 30;

    private static final Set<AppointmentStatus> ACTIVE_LIMIT_STATUSES = Set.of(
            AppointmentStatus.PENDING,
            AppointmentStatus.CONFIRMED
    );
    private static final Set<AppointmentStatus> CANCELLABLE_STATUSES = Set.of(
            AppointmentStatus.PENDING,
            AppointmentStatus.CONFIRMED
    );
    private static final Set<AppointmentStatus> OVERLAP_CHECK_STATUSES = Set.of(
            AppointmentStatus.PENDING,
            AppointmentStatus.CONFIRMED,
            AppointmentStatus.CHECKED_IN
    );
    private static final Set<AppointmentStatus> UPCOMING_STATUSES = Set.of(
            AppointmentStatus.PENDING,
            AppointmentStatus.CONFIRMED,
            AppointmentStatus.CHECKED_IN
    );
    private static final Set<AppointmentStatus> HISTORY_STATUSES = Set.of(
            AppointmentStatus.COMPLETED,
            AppointmentStatus.CANCELLED,
            AppointmentStatus.REJECTED,
            AppointmentStatus.NO_SHOW
    );

    private static final DateTimeFormatter CODE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Object CODE_GENERATION_LOCK = new Object();
    private static final Object QUEUE_NUMBER_LOCK = new Object();

    private final AppointmentRepository appointmentRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final DoctorLeaveRepository doctorLeaveRepository;
    private final UserRepository userRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final AppointmentNotificationService appointmentNotificationService;
    private final SystemAuditService systemAuditService;
    private final AppointmentStateMachine appointmentStateMachine;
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

        return toResponse(saved, actorRole, now);
    }

    @Transactional(readOnly = true)
    public PageResponse<AppointmentResponse> getAppointments(
            Long actorUserId,
            Role actorRole,
            String tab,
            AppointmentStatus status,
            LocalDate date,
            LocalDate fromDate,
            LocalDate toDate,
            Long doctorId,
            Long patientId,
            String keyword,
            int page,
            int size
    ) {
        if (page < 0) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PAGINATION",
                    "Số trang (page) phải lớn hơn hoặc bằng 0."
            );
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PAGINATION",
                    "Kích thước trang (size) phải trong khoảng từ 1 đến " + MAX_PAGE_SIZE + "."
            );
        }
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_RANGE",
                    "Ngày bắt đầu (fromDate) phải nhỏ hơn hoặc bằng ngày kết thúc (toDate)."
            );
        }

        String normalizedTab = normalizeTab(tab);

        Long effectivePatientId = patientId;
        Long effectiveDoctorId = doctorId;

        if (actorRole == Role.PATIENT) {
            Patient ownPatient = patientRepository.findByUserId(actorUserId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Không tìm thấy hồ sơ bệnh nhân gắn với tài khoản hiện tại."
                    ));
            // Chống IDOR: Bệnh nhân luôn bị khóa phạm vi về chính mình
            effectivePatientId = ownPatient.getId();
            effectiveDoctorId = doctorId;
        } else if (actorRole == Role.DOCTOR) {
            Doctor ownDoctor = doctorRepository.findByUserId(actorUserId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Không tìm thấy hồ sơ bác sĩ gắn với tài khoản hiện tại."
                    ));
            // Chống IDOR: Bác sĩ luôn bị khóa phạm vi về lịch phân công cho mình
            effectiveDoctorId = ownDoctor.getId();
        } else if (actorRole != Role.RECEPTIONIST && actorRole != Role.ADMIN) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Bạn không có quyền truy cập danh sách lịch khám."
            );
        }

        Sort sort = "HISTORY".equals(normalizedTab)
                ? Sort.by(Sort.Direction.DESC, "timeSlot.slotDate", "timeSlot.startTime", "id")
                : Sort.by(Sort.Direction.ASC, "timeSlot.slotDate", "timeSlot.startTime", "id");
        Pageable pageable = PageRequest.of(page, size, sort);

        Specification<Appointment> spec = buildSearchSpecification(
                effectivePatientId,
                effectiveDoctorId,
                normalizedTab,
                status,
                date,
                fromDate,
                toDate,
                normalizeOptionalText(keyword)
        );

        LocalDateTime now = LocalDateTime.now(clinicClock);
        Page<AppointmentResponse> resultPage = appointmentRepository.findAll(spec, pageable)
                .map(appointment -> toResponse(appointment, actorRole, now));

        return PageResponse.from(resultPage);
    }

    @Transactional(readOnly = true)
    public AppointmentResponse getAppointmentDetail(
            Long appointmentId,
            Long actorUserId,
            Role actorRole
    ) {
        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        assertCanViewAppointment(appointment, actorUserId, actorRole);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        return toResponse(appointment, actorRole, now);
    }

    @Transactional
    public AppointmentResponse cancelAppointment(
            Long appointmentId,
            CancelAppointmentRequest request,
            Long actorUserId,
            Role actorRole,
            String clientIp
    ) {
        boolean isPatient = actorRole == Role.PATIENT;
        boolean isReceptionist = actorRole == Role.RECEPTIONIST;
        if (!isPatient && !isReceptionist) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Chỉ Bệnh nhân hoặc Lễ tân mới được phép hủy lịch khám."
            );
        }

        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        if (isPatient) {
            User ownerUser = appointment.getPatient() != null ? appointment.getPatient().getUser() : null;
            if (ownerUser == null || !ownerUser.getId().equals(actorUserId)) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "ACCESS_DENIED",
                        "Bạn không có quyền hủy lịch khám của bệnh nhân khác."
                );
            }
        }

        AppointmentStatus previousStatus = appointment.getStatus();
        appointmentStateMachine.validateTransition(previousStatus, AppointmentStatus.CANCELLED);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        TimeSlot slot = appointment.getTimeSlot();
        LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
        LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());

        if (isPatient && slotStart.isBefore(now.plusHours(PATIENT_MIN_CANCEL_HOURS))) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CANCEL_DEADLINE_EXCEEDED",
                    "Chỉ có thể tự hủy lịch trước giờ khám tối thiểu 4 giờ. Vui lòng liên hệ lễ tân qua hotline phòng khám."
            );
        }

        releaseSlotWithOptimisticLock(slot, slotEnd, now);

        User actorUser = userRepository.findById(actorUserId).orElse(null);
        String trimmedReason = request.cancelReason().trim();

        appointment.setStatus(AppointmentStatus.CANCELLED);
        appointment.setCancelReason(trimmedReason);
        appointment.setCancelledBy(actorUser);
        appointment.setCancelledAt(now);
        appointment.setRequiresReschedule(Boolean.FALSE);

        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        appointmentNotificationService.notifyAppointmentCancelled(saved, previousStatus, actorRole);

        systemAuditService.record(
                actorUser,
                "APPOINTMENT_CANCELLED",
                "Appointment",
                String.valueOf(saved.getId()),
                clientIp,
                "code=" + saved.getAppointmentCode()
                        + ", previousStatus=" + previousStatus
                        + ", actorRole=" + actorRole
                        + ", timeSlotId=" + slot.getId()
        );

        return toResponse(saved, actorRole, now);
    }

    @Transactional
    public AppointmentResponse rescheduleAppointment(
            Long appointmentId,
            RescheduleAppointmentRequest request,
            Long actorUserId,
            Role actorRole,
            String clientIp
    ) {
        boolean isPatient = actorRole == Role.PATIENT;
        boolean isReceptionist = actorRole == Role.RECEPTIONIST;
        if (!isPatient && !isReceptionist) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Chỉ Bệnh nhân hoặc Lễ tân mới được phép đổi lịch khám."
            );
        }

        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        if (isPatient) {
            User ownerUser = appointment.getPatient() != null ? appointment.getPatient().getUser() : null;
            if (ownerUser == null || !ownerUser.getId().equals(actorUserId)) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "ACCESS_DENIED",
                        "Bạn không có quyền đổi lịch khám của bệnh nhân khác."
                );
            }
        }

        AppointmentStatus previousStatus = appointment.getStatus();
        if (!CANCELLABLE_STATUSES.contains(previousStatus)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_STATUS_TRANSITION",
                    "Không thể đổi lịch khám đang ở trạng thái " + previousStatus + "."
            );
        }

        TimeSlot oldSlot = appointment.getTimeSlot();
        if (oldSlot.getId().equals(request.newTimeSlotId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SAME_TIME_SLOT",
                    "Khung giờ mới phải khác khung giờ hiện tại của lịch khám."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDate today = now.toLocalDate();
        LocalDateTime oldSlotStart = LocalDateTime.of(oldSlot.getSlotDate(), oldSlot.getStartTime());
        LocalDateTime oldSlotEnd = LocalDateTime.of(oldSlot.getSlotDate(), oldSlot.getEndTime());

        boolean exemptFromLimits = Boolean.TRUE.equals(appointment.getRequiresReschedule());
        int currentRescheduleCount = appointment.getRescheduleCount() != null ? appointment.getRescheduleCount() : 0;

        // BR-12 & A1: Kiểm tra giới hạn 2 lần và thời hạn trước 4 giờ đối với Bệnh nhân (miễn trừ nếu requires_reschedule = true)
        if (isPatient && !exemptFromLimits) {
            if (currentRescheduleCount >= MAX_RESCHEDULE_COUNT) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "RESCHEDULE_LIMIT_EXCEEDED",
                        "Đã đạt giới hạn đổi lịch tối đa 2 lần cho lịch hẹn này."
                );
            }
            if (oldSlotStart.isBefore(now.plusHours(PATIENT_MIN_CANCEL_HOURS))) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "RESCHEDULE_DEADLINE_EXCEEDED",
                        "Chỉ có thể tự đổi lịch trước giờ khám tối thiểu 4 giờ. Vui lòng liên hệ lễ tân qua hotline phòng khám."
                );
            }
        }

        TimeSlot newSlot = timeSlotRepository.findWithDoctorDetailsById(request.newTimeSlotId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy khung giờ khám mới với mã " + request.newTimeSlotId()
                ));

        Doctor oldDoctor = appointment.getDoctor();
        Doctor newDoctor = newSlot.getDoctor();
        assertDoctorActive(newDoctor);

        boolean sameDoctor = newDoctor.getId().equals(oldDoctor.getId());
        if (isPatient && !sameDoctor
                && !newDoctor.getSpecialty().getId().equals(oldDoctor.getSpecialty().getId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DIFFERENT_SPECIALTY_NOT_ALLOWED",
                    "Bệnh nhân chỉ có thể đổi sang bác sĩ khác trong cùng chuyên khoa."
            );
        }

        LocalDateTime newSlotStart = LocalDateTime.of(newSlot.getSlotDate(), newSlot.getStartTime());
        LocalDateTime newSlotEnd = LocalDateTime.of(newSlot.getSlotDate(), newSlot.getEndTime());

        // BR-08: Thời gian khung giờ mới
        validateBookingTimeWindow(newSlot, newSlotStart, newSlotEnd, now, today, isReceptionist);

        // BR-09: Slot mới còn trống & bác sĩ mới không nghỉ phép
        validateSlotAvailabilityAndDoctorLeave(newSlot, newDoctor, newSlotStart, newSlotEnd);

        // BR-10: Bệnh nhân không bị trùng khung giờ với lịch hẹn khác (loại trừ chính lịch đang đổi)
        boolean hasOverlap = appointmentRepository.existsPatientTimeOverlapExcludingAppointment(
                appointment.getPatient().getId(),
                appointment.getId(),
                OVERLAP_CHECK_STATUSES,
                newSlot.getSlotDate(),
                newSlot.getStartTime(),
                newSlot.getEndTime()
        );
        if (hasOverlap) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PATIENT_TIME_CONFLICT",
                    "Bệnh nhân đã có lịch khám khác trùng khung giờ này."
            );
        }

        // BR-12 nguyên tử: GIỮ chỗ slot mới TRƯỚC rồi mới GIẢI PHÓNG slot cũ
        reserveSlotWithOptimisticLock(newSlot);
        releaseSlotWithOptimisticLock(oldSlot, oldSlotEnd, now);

        appointment.setDoctor(newDoctor);
        appointment.setTimeSlot(newSlot);
        if (!exemptFromLimits) {
            appointment.setRescheduleCount(currentRescheduleCount + 1);
        }
        appointment.setRequiresReschedule(Boolean.FALSE);
        appointment.setReminder24hSent(Boolean.FALSE);
        appointment.setReminder2hSent(Boolean.FALSE);

        // BR-12: Đổi sang bác sĩ khác -> PENDING; cùng bác sĩ & đã xác nhận -> giữ CONFIRMED
        if (previousStatus == AppointmentStatus.CONFIRMED && !sameDoctor) {
            appointment.setStatus(AppointmentStatus.PENDING);
            appointment.setConfirmedBy(null);
            appointment.setConfirmedAt(null);
        }

        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        String normalizedReason = normalizeOptionalText(request.reason());
        appointmentNotificationService.notifyAppointmentRescheduled(
                saved, oldSlot, oldDoctor, previousStatus, actorRole, normalizedReason
        );

        User actorUser = userRepository.findById(actorUserId).orElse(null);
        systemAuditService.record(
                actorUser,
                "APPOINTMENT_RESCHEDULED",
                "Appointment",
                String.valueOf(saved.getId()),
                clientIp,
                "code=" + saved.getAppointmentCode()
                        + ", oldSlotId=" + oldSlot.getId()
                        + ", newSlotId=" + newSlot.getId()
                        + ", oldDoctorId=" + oldDoctor.getId()
                        + ", newDoctorId=" + newDoctor.getId()
                        + ", previousStatus=" + previousStatus
                        + ", newStatus=" + saved.getStatus()
                        + ", rescheduleCount=" + saved.getRescheduleCount()
                        + ", exempt=" + exemptFromLimits
                        + (normalizedReason != null ? ", reason=" + normalizedReason : "")
        );

        return toResponse(saved, actorRole, now);
    }

    @Transactional
    public AppointmentResponse confirmAppointment(
            Long appointmentId,
            Long actorUserId,
            Role actorRole,
            String clientIp
    ) {
        assertCanManagePendingQueue(actorRole, "xác nhận");

        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        AppointmentStatus previousStatus = appointment.getStatus();
        appointmentStateMachine.validateTransitionOrConflict(previousStatus, AppointmentStatus.CONFIRMED);

        TimeSlot slot = appointment.getTimeSlot();
        if (slot.getStatus() == TimeSlotStatus.BLOCKED) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_BLOCKED",
                    "Khung giờ của lịch khám này đã bị khóa do bác sĩ nghỉ, không thể xác nhận."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        User actorUser = userRepository.findById(actorUserId).orElse(null);

        appointment.setStatus(AppointmentStatus.CONFIRMED);
        appointment.setConfirmedBy(actorUser);
        appointment.setConfirmedAt(now);
        appointment.setRejectReason(null);

        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        appointmentNotificationService.notifyAppointmentConfirmed(saved);

        systemAuditService.record(
                actorUser,
                "APPOINTMENT_CONFIRMED",
                "Appointment",
                String.valueOf(saved.getId()),
                clientIp,
                "code=" + saved.getAppointmentCode()
                        + ", previousStatus=" + previousStatus
                        + ", actorRole=" + actorRole
                        + ", timeSlotId=" + slot.getId()
        );

        return toResponse(saved, actorRole, now);
    }

    @Transactional
    public AppointmentResponse rejectAppointment(
            Long appointmentId,
            RejectAppointmentRequest request,
            Long actorUserId,
            Role actorRole,
            String clientIp
    ) {
        assertCanManagePendingQueue(actorRole, "từ chối");

        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        AppointmentStatus previousStatus = appointment.getStatus();
        appointmentStateMachine.validateTransitionOrConflict(previousStatus, AppointmentStatus.REJECTED);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        TimeSlot slot = appointment.getTimeSlot();
        LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());

        releaseSlotWithOptimisticLock(slot, slotEnd, now);

        User actorUser = userRepository.findById(actorUserId).orElse(null);
        String trimmedReason = request.rejectReason().trim();

        appointment.setStatus(AppointmentStatus.REJECTED);
        appointment.setRejectReason(trimmedReason);
        appointment.setRequiresReschedule(Boolean.FALSE);

        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        appointmentNotificationService.notifyAppointmentRejected(saved);

        systemAuditService.record(
                actorUser,
                "APPOINTMENT_REJECTED",
                "Appointment",
                String.valueOf(saved.getId()),
                clientIp,
                "code=" + saved.getAppointmentCode()
                        + ", previousStatus=" + previousStatus
                        + ", actorRole=" + actorRole
                        + ", timeSlotId=" + slot.getId()
                        + ", rejectReason=" + trimmedReason
        );

        return toResponse(saved, actorRole, now);
    }

    @Transactional
    public AppointmentResponse checkInAppointment(
            Long appointmentId,
            CheckInAppointmentRequest request,
            Long actorUserId,
            Role actorRole,
            String clientIp
    ) {
        if (actorRole != Role.RECEPTIONIST) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Chỉ Lễ tân mới được phép thực hiện check-in cho bệnh nhân."
            );
        }

        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        AppointmentStatus previousStatus = appointment.getStatus();
        appointmentStateMachine.validateTransition(previousStatus, AppointmentStatus.CHECKED_IN);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        TimeSlot slot = appointment.getTimeSlot();
        LocalDate slotDate = slot.getSlotDate();
        LocalDateTime slotStart = LocalDateTime.of(slotDate, slot.getStartTime());

        boolean lateOverride = request != null && Boolean.TRUE.equals(request.lateOverride());
        String note = request != null ? normalizeOptionalText(request.note()) : null;

        // BR-15: Đúng ngày khám, từ 60 phút trước đến 15 phút sau (mở rộng 16–30 phút khi lateOverride=true)
        if (!slotDate.equals(now.toLocalDate())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CHECK_IN_WRONG_DATE",
                    "Chỉ được phép check-in cho lịch khám vào đúng ngày khám (" + slotDate + ")."
            );
        }

        LocalDateTime earliestCheckIn = slotStart.minusMinutes(CHECK_IN_EARLY_WINDOW_MINUTES);
        if (now.isBefore(earliestCheckIn)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CHECK_IN_TOO_EARLY",
                    "Chưa đến thời gian check-in. Chỉ cho phép check-in từ 60 phút trước giờ bắt đầu khung giờ khám."
            );
        }

        LocalDateTime graceDeadline = slotStart.plusMinutes(CHECK_IN_GRACE_MINUTES);
        LocalDateTime lateOverrideDeadline = slotStart.plusMinutes(CHECK_IN_LATE_OVERRIDE_MAX_MINUTES);
        if (now.isAfter(lateOverrideDeadline)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CHECK_IN_TOO_LATE",
                    "Đã quá thời hạn check-in (quá 30 phút sau giờ bắt đầu khung giờ khám)."
            );
        }

        boolean isLateCheckIn = now.isAfter(graceDeadline);
        if (isLateCheckIn && !lateOverride) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CHECK_IN_LATE_CONFIRMATION_REQUIRED",
                    "Bệnh nhân đến trễ so với khung giờ (16–30 phút). Vui lòng xác nhận check-in trễ (lateOverride=true) nếu bác sĩ đồng ý."
            );
        }

        int nextQueueNumber = allocateQueueNumber(appointment.getDoctor().getId(), slot);

        appointment.setStatus(AppointmentStatus.CHECKED_IN);
        appointment.setCheckedInAt(now);
        appointment.setQueueNumber(nextQueueNumber);

        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        appointmentNotificationService.notifyAppointmentCheckedIn(saved, isLateCheckIn);

        User actorUser = userRepository.findById(actorUserId).orElse(null);
        systemAuditService.record(
                actorUser,
                "APPOINTMENT_CHECKED_IN",
                "Appointment",
                String.valueOf(saved.getId()),
                clientIp,
                "code=" + saved.getAppointmentCode()
                        + ", previousStatus=" + previousStatus
                        + ", queueNumber=" + nextQueueNumber
                        + ", lateOverride=" + isLateCheckIn
                        + (note != null ? ", note=" + note : "")
        );

        return toResponse(saved, actorRole, now);
    }

    @Transactional
    public AppointmentResponse completeAppointment(
            Long appointmentId,
            CompleteAppointmentRequest request,
            Long actorUserId,
            Role actorRole,
            String clientIp
    ) {
        if (actorRole != Role.DOCTOR) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Chỉ Bác sĩ mới được phép hoàn thành buổi khám."
            );
        }

        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        User assignedDoctorUser = appointment.getDoctor() != null ? appointment.getDoctor().getUser() : null;
        if (assignedDoctorUser == null || !assignedDoctorUser.getId().equals(actorUserId)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Bạn chỉ được hoàn thành buổi khám được phân công cho mình."
            );
        }

        AppointmentStatus previousStatus = appointment.getStatus();
        appointmentStateMachine.validateTransition(previousStatus, AppointmentStatus.COMPLETED);

        // FR-APT-03 E1: Phải lưu hồ sơ bệnh án có chẩn đoán trước khi hoàn thành buổi khám
        if (!medicalRecordRepository.existsCompletedDiagnosisByAppointmentId(appointment.getId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "MEDICAL_RECORD_REQUIRED",
                    "Vui lòng tạo và lưu hồ sơ bệnh án (có chẩn đoán) trước khi hoàn thành buổi khám."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        String note = request != null ? normalizeOptionalText(request.note()) : null;

        appointment.setStatus(AppointmentStatus.COMPLETED);
        appointment.setCompletedAt(now);
        appointment.setRequiresReschedule(Boolean.FALSE);

        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        appointmentNotificationService.notifyAppointmentCompleted(saved);

        User actorUser = userRepository.findById(actorUserId).orElse(null);
        systemAuditService.record(
                actorUser,
                "APPOINTMENT_COMPLETED",
                "Appointment",
                String.valueOf(saved.getId()),
                clientIp,
                "code=" + saved.getAppointmentCode()
                        + ", previousStatus=" + previousStatus
                        + (note != null ? ", note=" + note : "")
        );

        return toResponse(saved, actorRole, now);
    }

    @Transactional
    public AppointmentResponse markNoShow(
            Long appointmentId,
            MarkNoShowRequest request,
            Long actorUserId,
            Role actorRole,
            String clientIp
    ) {
        if (actorRole != Role.RECEPTIONIST) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Chỉ Lễ tân mới được phép đánh dấu bệnh nhân vắng mặt (NO_SHOW)."
            );
        }

        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        AppointmentStatus previousStatus = appointment.getStatus();
        appointmentStateMachine.validateTransition(previousStatus, AppointmentStatus.NO_SHOW);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        TimeSlot slot = appointment.getTimeSlot();
        LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());

        // BR-16 & FR-APT-03 E2: Chỉ đánh dấu NO_SHOW khi đã quá 15 phút kể từ giờ bắt đầu slot
        if (now.isBefore(slotStart.plusMinutes(NO_SHOW_MANUAL_DELAY_MINUTES))) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "NO_SHOW_TOO_EARLY",
                    "Chỉ có thể đánh dấu vắng mặt (NO_SHOW) sau khi quá 15 phút kể từ giờ bắt đầu khung giờ khám."
            );
        }

        String note = request != null ? normalizeOptionalText(request.note()) : null;

        appointment.setStatus(AppointmentStatus.NO_SHOW);
        appointment.setRequiresReschedule(Boolean.FALSE);

        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        appointmentNotificationService.notifyAppointmentNoShow(saved, false);

        User actorUser = userRepository.findById(actorUserId).orElse(null);
        systemAuditService.record(
                actorUser,
                "APPOINTMENT_NO_SHOW",
                "Appointment",
                String.valueOf(saved.getId()),
                clientIp,
                "code=" + saved.getAppointmentCode()
                        + ", previousStatus=" + previousStatus
                        + ", mode=MANUAL"
                        + (note != null ? ", note=" + note : "")
        );

        return toResponse(saved, actorRole, now);
    }

    /**
     * Tác vụ nền tự động đánh dấu NO_SHOW cho các lịch CONFIRMED quá 30 phút sau giờ bắt đầu slot (FR-APT-03 A2, BR-16).
     */
    @Transactional
    public int autoMarkNoShowAppointments() {
        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDateTime cutoff = now.minusMinutes(NO_SHOW_AUTO_DELAY_MINUTES);

        List<Appointment> overdueAppointments = appointmentRepository.findOverdueAppointmentsForAutoNoShow(
                AppointmentStatus.CONFIRMED,
                cutoff.toLocalDate(),
                cutoff.toLocalTime()
        );

        int markedCount = 0;
        for (Appointment appointment : overdueAppointments) {
            if (!appointmentStateMachine.canTransition(appointment.getStatus(), AppointmentStatus.NO_SHOW)) {
                continue;
            }
            AppointmentStatus previousStatus = appointment.getStatus();
            appointment.setStatus(AppointmentStatus.NO_SHOW);
            appointment.setRequiresReschedule(Boolean.FALSE);
            Appointment saved = appointmentRepository.saveAndFlush(appointment);

            appointmentNotificationService.notifyAppointmentNoShow(saved, true);
            systemAuditService.record(
                    null,
                    "APPOINTMENT_AUTO_NO_SHOW",
                    "Appointment",
                    String.valueOf(saved.getId()),
                    "SYSTEM",
                    "code=" + saved.getAppointmentCode()
                            + ", previousStatus=" + previousStatus
                            + ", mode=AUTO"
                            + ", cutoff=" + cutoff
            );
            markedCount++;
        }

        return markedCount;
    }

    private int allocateQueueNumber(Long doctorId, TimeSlot slot) {
        synchronized (QUEUE_NUMBER_LOCK) {
            Integer currentMax;
            if (slot.getSchedule() != null && slot.getSchedule().getId() != null) {
                currentMax = appointmentRepository.findMaxQueueNumberByDoctorAndScheduleAndDate(
                        doctorId,
                        slot.getSchedule().getId(),
                        slot.getSlotDate()
                );
            } else {
                currentMax = appointmentRepository.findMaxQueueNumberByDoctorAndDate(
                        doctorId,
                        slot.getSlotDate()
                );
            }
            return (currentMax != null ? currentMax : 0) + 1;
        }
    }

    private void assertCanManagePendingQueue(Role actorRole, String actionLabel) {
        if (actorRole != Role.RECEPTIONIST && actorRole != Role.ADMIN) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Chỉ Lễ tân hoặc Quản trị viên mới được phép " + actionLabel + " lịch khám."
            );
        }
    }

    private void assertCanViewAppointment(Appointment appointment, Long actorUserId, Role actorRole) {
        if (actorRole == Role.RECEPTIONIST || actorRole == Role.ADMIN) {
            return;
        }
        if (actorRole == Role.PATIENT) {
            User ownerUser = appointment.getPatient() != null ? appointment.getPatient().getUser() : null;
            if (ownerUser == null || !ownerUser.getId().equals(actorUserId)) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "ACCESS_DENIED",
                        "Bạn không có quyền xem chi tiết lịch khám của bệnh nhân khác."
                );
            }
            return;
        }
        if (actorRole == Role.DOCTOR) {
            User assignedDoctorUser = appointment.getDoctor() != null ? appointment.getDoctor().getUser() : null;
            if (assignedDoctorUser == null || !assignedDoctorUser.getId().equals(actorUserId)) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "ACCESS_DENIED",
                        "Bạn chỉ được xem chi tiết lịch khám được phân công cho mình."
                );
            }
            return;
        }
        throw new BusinessException(
                HttpStatus.FORBIDDEN,
                "ACCESS_DENIED",
                "Bạn không có quyền xem chi tiết lịch khám này."
        );
    }

    private AppointmentResponse toResponse(Appointment appointment, Role actorRole, LocalDateTime now) {
        boolean canCancel = false;
        boolean canReschedule = false;
        String actionBlockedReason = null;

        boolean cancellableStatus = CANCELLABLE_STATUSES.contains(appointment.getStatus());
        if (cancellableStatus) {
            if (actorRole == Role.PATIENT) {
                TimeSlot slot = appointment.getTimeSlot();
                LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
                boolean withinFourHours = slotStart.isBefore(now.plusHours(PATIENT_MIN_CANCEL_HOURS));
                int rescheduleCount = appointment.getRescheduleCount() != null ? appointment.getRescheduleCount() : 0;
                boolean exemptReschedule = Boolean.TRUE.equals(appointment.getRequiresReschedule());

                canCancel = !withinFourHours;
                canReschedule = exemptReschedule || (!withinFourHours && rescheduleCount < MAX_RESCHEDULE_COUNT);

                if (!canCancel && !canReschedule) {
                    actionBlockedReason = withinFourHours
                            ? "Chỉ có thể tự hủy/đổi lịch trước giờ khám tối thiểu 4 giờ. Vui lòng liên hệ lễ tân qua hotline phòng khám."
                            : "Đã đạt giới hạn đổi lịch tối đa 2 lần cho lịch hẹn này.";
                } else if (!canCancel) {
                    actionBlockedReason = "Chỉ có thể tự hủy lịch trước giờ khám tối thiểu 4 giờ. Vui lòng liên hệ lễ tân qua hotline phòng khám.";
                } else if (!canReschedule) {
                    actionBlockedReason = "Đã đạt giới hạn đổi lịch tối đa 2 lần cho lịch hẹn này.";
                }
            } else if (actorRole == Role.RECEPTIONIST) {
                canCancel = true;
                canReschedule = true;
            }
        }

        return AppointmentResponse.from(appointment, canCancel, canReschedule, actionBlockedReason);
    }

    private String normalizeTab(String tab) {
        if (tab == null || tab.isBlank()) {
            return null;
        }
        String normalized = tab.trim().toUpperCase(Locale.ROOT);
        if (!"UPCOMING".equals(normalized) && !"HISTORY".equals(normalized)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TAB_FILTER",
                    "Giá trị tab không hợp lệ. Chỉ chấp nhận UPCOMING hoặc HISTORY."
            );
        }
        return normalized;
    }

    private Specification<Appointment> buildSearchSpecification(
            Long patientId,
            Long doctorId,
            String tab,
            AppointmentStatus status,
            LocalDate date,
            LocalDate fromDate,
            LocalDate toDate,
            String keyword
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            Join<Appointment, TimeSlot> slotJoin = root.join("timeSlot");

            if (patientId != null) {
                predicates.add(cb.equal(root.get("patient").get("id"), patientId));
            }
            if (doctorId != null) {
                predicates.add(cb.equal(root.get("doctor").get("id"), doctorId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            } else if ("UPCOMING".equals(tab)) {
                predicates.add(root.get("status").in(UPCOMING_STATUSES));
            } else if ("HISTORY".equals(tab)) {
                predicates.add(root.get("status").in(HISTORY_STATUSES));
            }

            if (date != null) {
                predicates.add(cb.equal(slotJoin.get("slotDate"), date));
            }
            if (fromDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(slotJoin.get("slotDate"), fromDate));
            }
            if (toDate != null) {
                predicates.add(cb.lessThanOrEqualTo(slotJoin.get("slotDate"), toDate));
            }

            if (keyword != null) {
                String pattern = "%" + keyword.toLowerCase(Locale.ROOT) + "%";
                Join<Appointment, Patient> patientJoin = root.join("patient");
                Join<Appointment, Doctor> doctorJoin = root.join("doctor");
                Join<Doctor, User> doctorUserJoin = doctorJoin.join("user");

                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("appointmentCode")), pattern),
                        cb.like(cb.lower(patientJoin.get("fullName")), pattern),
                        cb.like(cb.lower(patientJoin.get("patientCode")), pattern),
                        cb.like(cb.lower(doctorUserJoin.get("fullName")), pattern)
                ));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private void releaseSlotWithOptimisticLock(TimeSlot slot, LocalDateTime slotEnd, LocalDateTime now) {
        int currentBooked = slot.getBookedCount() != null ? slot.getBookedCount() : 0;
        int nextBooked = Math.max(0, currentBooked - 1);
        slot.setBookedCount(nextBooked);

        int maxPatients = slot.getMaxPatients() != null ? slot.getMaxPatients() : 1;
        if (slot.getStatus() == TimeSlotStatus.FULL
                && nextBooked < maxPatients
                && slotEnd.isAfter(now)) {
            slot.setStatus(TimeSlotStatus.AVAILABLE);
        }

        try {
            timeSlotRepository.saveAndFlush(slot);
        } catch (OptimisticLockingFailureException | OptimisticLockException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_CONCURRENT_MODIFICATION",
                    "Khung giờ đang được cập nhật đồng thời, vui lòng thử lại."
            );
        }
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

        assertDoctorActive(doctor);
        return doctor;
    }

    private void assertDoctorActive(Doctor doctor) {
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
