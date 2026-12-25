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
import com.clinic.booking.util.SqlLikeUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Slf4j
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

    @PersistenceContext
    private EntityManager entityManager;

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

        // Thứ tự khóa chuẩn để tránh deadlock: Patient trước -> TimeSlot sau
        patientRepository.findByIdForUpdate(patient.getId());
        TimeSlot slot = resolveSlotForDoctorWithLock(request.timeSlotId(), doctor);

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
            String msg = ex.getMostSpecificCause() != null ? ex.getMostSpecificCause().getMessage() : "";
            if (msg != null && msg.toLowerCase(Locale.ROOT).contains("appointment_code")) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "APPOINTMENT_CODE_CONFLICT",
                        "Hệ thống vừa gặp xung đột mã lịch khám, vui lòng thử lại."
                );
            }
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

        return toResponse(saved, actorRole, now, false);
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
        Page<Appointment> appointmentPage = appointmentRepository.findAll(spec, pageable);

        List<Long> pageIds = appointmentPage.getContent().stream()
                .map(Appointment::getId)
                .toList();
        Set<Long> emrAppointmentIds = Collections.emptySet();
        if (!pageIds.isEmpty()) {
            Set<Long> found = medicalRecordRepository.findAppointmentIdsWithMedicalRecord(pageIds);
            if (found != null) {
                emrAppointmentIds = found;
            }
        }
        Set<Long> finalEmrIds = emrAppointmentIds;

        Page<AppointmentResponse> resultPage = appointmentPage
                .map(appointment -> toResponse(appointment, actorRole, now, finalEmrIds.contains(appointment.getId())));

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
        boolean hasEmr = medicalRecordRepository.existsByAppointmentId(appointment.getId());
        return toResponse(appointment, actorRole, now, hasEmr);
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

        String trimmedReason = request.cancelReason().trim();
        if (trimmedReason.length() < 5 || trimmedReason.length() > 500) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CANCEL_REASON",
                    "Lý do hủy lịch phải từ 5 đến 500 ký tự."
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
        TimeSlot slot = lockAndRefreshManagedSlot(appointment.getTimeSlot());
        LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
        LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());

        boolean exemptFromDeadline = Boolean.TRUE.equals(appointment.getRequiresReschedule());
        if (isPatient && !exemptFromDeadline && slotStart.isBefore(now.plusHours(PATIENT_MIN_CANCEL_HOURS))) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CANCEL_DEADLINE_EXCEEDED",
                    "Chỉ có thể tự hủy lịch trước giờ khám tối thiểu 4 giờ. Vui lòng liên hệ lễ tân qua hotline phòng khám."
            );
        }

        releaseSlotWithOptimisticLock(slot, slotEnd, now);

        User actorUser = userRepository.findById(actorUserId).orElse(null);

        appointment.setStatus(AppointmentStatus.CANCELLED);
        appointment.setCancelReason(trimmedReason);
        appointment.setCancelledBy(actorUser);
        appointment.setCancelledAt(now);
        appointment.setRequiresReschedule(Boolean.FALSE);

        Appointment saved = saveAppointmentOptimistically(appointment);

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

        return toResponse(saved, actorRole, now, false);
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

        TimeSlot currentOldSlot = appointment.getTimeSlot();
        Long oldSlotId = currentOldSlot.getId();
        Long newSlotId = request.newTimeSlotId();
        if (oldSlotId.equals(newSlotId)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SAME_TIME_SLOT",
                    "Khung giờ mới phải khác khung giờ hiện tại của lịch khám."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDate today = now.toLocalDate();
        LocalDateTime initialOldSlotStart = LocalDateTime.of(currentOldSlot.getSlotDate(), currentOldSlot.getStartTime());

        boolean exemptFromLimits = Boolean.TRUE.equals(appointment.getRequiresReschedule());
        int currentRescheduleCount = appointment.getRescheduleCount() != null ? appointment.getRescheduleCount() : 0;

        // BR-12 & A1: Kiểm tra giới hạn 2 lần và thời hạn trước 4 giờ đối với Bệnh nhân trước khi khóa slot mới
        if (isPatient && !exemptFromLimits) {
            if (currentRescheduleCount >= MAX_RESCHEDULE_COUNT) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "RESCHEDULE_LIMIT_EXCEEDED",
                        "Đã đạt giới hạn đổi lịch tối đa 2 lần cho lịch hẹn này."
                );
            }
            if (initialOldSlotStart.isBefore(now.plusHours(PATIENT_MIN_CANCEL_HOURS))) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "RESCHEDULE_DEADLINE_EXCEEDED",
                        "Chỉ có thể tự đổi lịch trước giờ khám tối thiểu 4 giờ. Vui lòng liên hệ lễ tân qua hotline phòng khám."
                );
            }
        }

        // Khóa chuẩn tránh deadlock: Patient trước -> 2 TimeSlot theo thứ tự ID tăng dần
        patientRepository.findByIdForUpdate(appointment.getPatient().getId());
        TimeSlot oldSlot;
        TimeSlot newSlot;
        if (oldSlotId < newSlotId) {
            oldSlot = lockAndRefreshManagedSlot(currentOldSlot);
            newSlot = timeSlotRepository.findByIdForUpdate(newSlotId)
                    .or(() -> timeSlotRepository.findWithDoctorDetailsById(newSlotId))
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Không tìm thấy khung giờ khám mới với mã " + newSlotId
                    ));
        } else {
            newSlot = timeSlotRepository.findByIdForUpdate(newSlotId)
                    .or(() -> timeSlotRepository.findWithDoctorDetailsById(newSlotId))
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Không tìm thấy khung giờ khám mới với mã " + newSlotId
                    ));
            oldSlot = lockAndRefreshManagedSlot(currentOldSlot);
        }

        LocalDateTime oldSlotEnd = LocalDateTime.of(oldSlot.getSlotDate(), oldSlot.getEndTime());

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

        Appointment saved = saveAppointmentOptimistically(appointment);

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

        return toResponse(saved, actorRole, now, false);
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

        LocalDateTime now = LocalDateTime.now(clinicClock);
        TimeSlot slot = appointment.getTimeSlot();
        LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
        LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());

        if (!slotEnd.isAfter(now)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PAST_SLOT_NOT_ALLOWED",
                    "Không thể xác nhận lịch khám có khung giờ đã kết thúc."
            );
        }
        assertDoctorActive(appointment.getDoctor());

        if (slot.getStatus() == TimeSlotStatus.BLOCKED || Boolean.TRUE.equals(appointment.getRequiresReschedule())) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_BLOCKED",
                    "Khung giờ của lịch khám này đã bị khóa do bác sĩ nghỉ hoặc cần đổi lịch, không thể xác nhận."
            );
        }

        boolean hasApprovedLeave = !doctorLeaveRepository
                .findOverlappingLeaves(appointment.getDoctor().getId(), slotStart, slotEnd, List.of(LeaveStatus.APPROVED))
                .isEmpty();
        if (hasApprovedLeave) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "DOCTOR_ON_LEAVE",
                    "Bác sĩ có lịch nghỉ đã được duyệt trong khung giờ này, không thể xác nhận."
            );
        }

        User actorUser = userRepository.findById(actorUserId).orElse(null);

        appointment.setStatus(AppointmentStatus.CONFIRMED);
        appointment.setConfirmedBy(actorUser);
        appointment.setConfirmedAt(now);
        appointment.setRejectReason(null);

        Appointment saved = saveAppointmentOptimistically(appointment);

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

        return toResponse(saved, actorRole, now, false);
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

        String trimmedReason = request.rejectReason().trim();
        if (trimmedReason.length() < 5 || trimmedReason.length() > 500) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REJECT_REASON",
                    "Lý do từ chối lịch khám phải từ 5 đến 500 ký tự."
            );
        }

        Appointment appointment = appointmentRepository.findWithDetailsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy lịch khám với mã " + appointmentId
                ));

        AppointmentStatus previousStatus = appointment.getStatus();
        appointmentStateMachine.validateTransitionOrConflict(previousStatus, AppointmentStatus.REJECTED);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        TimeSlot slot = lockAndRefreshManagedSlot(appointment.getTimeSlot());
        LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());

        releaseSlotWithOptimisticLock(slot, slotEnd, now);

        User actorUser = userRepository.findById(actorUserId).orElse(null);

        appointment.setStatus(AppointmentStatus.REJECTED);
        appointment.setRejectReason(trimmedReason);
        appointment.setRequiresReschedule(Boolean.FALSE);

        Appointment saved = saveAppointmentOptimistically(appointment);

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

        return toResponse(saved, actorRole, now, false);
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

        if (slot.getStatus() == TimeSlotStatus.BLOCKED || Boolean.TRUE.equals(appointment.getRequiresReschedule())) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_BLOCKED",
                    "Khung giờ khám đã bị khóa do bác sĩ nghỉ hoặc đang chờ đổi lịch, không thể check-in."
            );
        }

        LocalDate slotDate = slot.getSlotDate();
        LocalDateTime slotStart = LocalDateTime.of(slotDate, slot.getStartTime());
        LocalDateTime slotEnd = LocalDateTime.of(slotDate, slot.getEndTime());

        boolean lateOverride = request != null && Boolean.TRUE.equals(request.lateOverride());
        String note = request != null ? normalizeOptionalText(request.note()) : null;

        // BR-15: Đúng ngày khám, từ 60 phút trước đến 15 phút sau (mở rộng 16–30 phút khi lateOverride=true)
        // Ngoại lệ hợp lý: lịch walk-in được Lễ tân tạo trong lúc khung giờ đang diễn ra (createdAt > slotStart) vẫn được check-in trước khi slot kết thúc
        if (!slotDate.equals(now.toLocalDate())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CHECK_IN_WRONG_DATE",
                    "Chỉ được phép check-in cho lịch khám vào đúng ngày khám (" + slotDate + ")."
            );
        }

        boolean bookedMidSlot = appointment.getCreatedAt() != null
                && appointment.getCreatedAt().isAfter(slotStart)
                && !now.isAfter(slotEnd);

        boolean isLateCheckIn = false;
        if (!bookedMidSlot) {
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

            isLateCheckIn = now.isAfter(graceDeadline);
            if (isLateCheckIn && !lateOverride) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "CHECK_IN_LATE_CONFIRMATION_REQUIRED",
                        "Bệnh nhân đến trễ so với khung giờ (16–30 phút). Vui lòng xác nhận check-in trễ (lateOverride=true) nếu bác sĩ đồng ý."
                );
            }
        }

        int nextQueueNumber = allocateQueueNumber(appointment.getDoctor().getId(), slot);

        appointment.setStatus(AppointmentStatus.CHECKED_IN);
        appointment.setCheckedInAt(now);
        appointment.setQueueNumber(nextQueueNumber);

        Appointment saved = saveAppointmentOptimistically(appointment);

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

        return toResponse(saved, actorRole, now, false);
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

        Appointment saved = saveAppointmentOptimistically(appointment);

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

        return toResponse(saved, actorRole, now, true);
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

        TimeSlot slot = appointment.getTimeSlot();
        if (slot.getStatus() == TimeSlotStatus.BLOCKED || Boolean.TRUE.equals(appointment.getRequiresReschedule())) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_BLOCKED",
                    "Không thể đánh dấu vắng mặt cho lịch khám bị ảnh hưởng bởi lịch nghỉ bác sĩ."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());

        // BR-16 & FR-APT-03 E2: Chỉ đánh dấu NO_SHOW khi đã quá 15 phút kể từ giờ bắt đầu slot
        if (!now.isAfter(slotStart.plusMinutes(NO_SHOW_MANUAL_DELAY_MINUTES))) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "NO_SHOW_TOO_EARLY",
                    "Chỉ có thể đánh dấu vắng mặt (NO_SHOW) sau khi quá 15 phút kể từ giờ bắt đầu khung giờ khám."
            );
        }

        String note = request != null ? normalizeOptionalText(request.note()) : null;

        appointment.setStatus(AppointmentStatus.NO_SHOW);
        appointment.setRequiresReschedule(Boolean.FALSE);

        Appointment saved = saveAppointmentOptimistically(appointment);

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

        return toResponse(saved, actorRole, now, false);
    }

    /**
     * Tác vụ nền tự động đánh dấu NO_SHOW cho các lịch CONFIRMED quá 30 phút sau giờ bắt đầu slot (FR-APT-03 A2, BR-16).
     * Bỏ qua an toàn các lịch đang chờ đổi lịch do bác sĩ nghỉ (requiresReschedule=true) hoặc khung giờ BLOCKED.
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
            if (Boolean.TRUE.equals(appointment.getRequiresReschedule())
                    || (appointment.getTimeSlot() != null && appointment.getTimeSlot().getStatus() == TimeSlotStatus.BLOCKED)) {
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
        // Khóa bi quan hàng bác sĩ ở tầng DB để tuần tự hóa cấp số thứ tự ngay cả khi chạy nhiều instance
        doctorRepository.findByIdForUpdate(doctorId);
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

    private TimeSlot lockAndRefreshManagedSlot(TimeSlot slot) {
        if (entityManager != null && slot != null && entityManager.contains(slot)) {
            // Làm mới trực tiếp từ DB dưới khóa PESSIMISTIC_WRITE để tránh stale L1 cache gây OptimisticLockException giả
            entityManager.refresh(slot, LockModeType.PESSIMISTIC_WRITE);
            return slot;
        }
        return timeSlotRepository.findByIdForUpdate(slot.getId()).orElse(slot);
    }

    private Appointment saveAppointmentOptimistically(Appointment appointment) {
        try {
            return appointmentRepository.saveAndFlush(appointment);
        } catch (OptimisticLockingFailureException | OptimisticLockException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "APPOINTMENT_STATUS_CONFLICT",
                    "Lịch khám vừa được cập nhật đồng thời bởi người khác, vui lòng tải lại và thử lại."
            );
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

    private AppointmentResponse toResponse(
            Appointment appointment,
            Role actorRole,
            LocalDateTime now,
            boolean hasMedicalRecord
    ) {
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

                canCancel = exemptReschedule || !withinFourHours;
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

        boolean isLockedAfter24h = appointment.getStatus() == AppointmentStatus.COMPLETED
                && appointment.getCompletedAt() != null
                && now.isAfter(appointment.getCompletedAt().plusHours(MedicalRecordService.EDIT_LOCK_HOURS));
        boolean includeClinicalDetails = actorRole == Role.DOCTOR || actorRole == Role.PATIENT;

        return AppointmentResponse.from(
                appointment,
                canCancel,
                canReschedule,
                actionBlockedReason,
                hasMedicalRecord,
                isLockedAfter24h,
                includeClinicalDetails,
                now.toLocalDate()
        );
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
            }
            if ("UPCOMING".equals(tab)) {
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
                String pattern = SqlLikeUtils.toContainsPattern(keyword);
                Join<Appointment, Patient> patientJoin = root.join("patient");
                Join<Appointment, Doctor> doctorJoin = root.join("doctor");
                Join<Doctor, User> doctorUserJoin = doctorJoin.join("user");

                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("appointmentCode")), pattern, SqlLikeUtils.ESCAPE_CHAR),
                        cb.like(cb.lower(patientJoin.get("fullName")), pattern, SqlLikeUtils.ESCAPE_CHAR),
                        cb.like(cb.lower(patientJoin.get("patientCode")), pattern, SqlLikeUtils.ESCAPE_CHAR),
                        cb.like(cb.lower(patientJoin.get("phone")), pattern, SqlLikeUtils.ESCAPE_CHAR),
                        cb.like(cb.lower(doctorUserJoin.get("fullName")), pattern, SqlLikeUtils.ESCAPE_CHAR)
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
        boolean userActive = doctor.getUser() != null
                && doctor.getUser().getStatus() == UserStatus.ACTIVE
                && (doctor.getUser().getRole() == null || doctor.getUser().getRole() == Role.DOCTOR);
        boolean specialtyActive = doctor.getSpecialty() != null && Boolean.TRUE.equals(doctor.getSpecialty().getIsActive());

        if (!doctorActive || !userActive || !specialtyActive) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DOCTOR_NOT_ACTIVE",
                    "Bác sĩ hoặc chuyên khoa hiện không hoạt động, không thể đặt lịch."
            );
        }
    }

    private TimeSlot resolveSlotForDoctorWithLock(Long timeSlotId, Doctor doctor) {
        TimeSlot slot = timeSlotRepository.findByIdForUpdate(timeSlotId)
                .or(() -> timeSlotRepository.findById(timeSlotId))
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
        Long seqValue = appointmentRepository.nextAppointmentCodeSequence();
        if (seqValue != null && seqValue > 0L) {
            String candidate = prefix + String.format("%04d", seqValue);
            if (!appointmentRepository.existsByAppointmentCode(candidate)) {
                return candidate;
            }
        }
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
        return prefix + (100000 + SECURE_RANDOM.nextInt(900000));
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
