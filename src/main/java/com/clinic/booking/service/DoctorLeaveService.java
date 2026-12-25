package com.clinic.booking.service;

import com.clinic.booking.dto.leave.AffectedAppointmentAction;
import com.clinic.booking.dto.leave.ApproveDoctorLeaveRequest;
import com.clinic.booking.dto.leave.CreateDoctorLeaveRequest;
import com.clinic.booking.dto.leave.DoctorLeaveImpactPreviewResponse;
import com.clinic.booking.dto.leave.DoctorLeaveResponse;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorLeave;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.LeaveStatus;
import com.clinic.booking.entity.LeaveType;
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
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DoctorLeaveService {

    private static final long MAX_LEAVE_RANGE_DAYS = 365L;
    private static final Set<AppointmentStatus> AFFECTED_STATUSES =
            EnumSet.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED);
    private static final Set<AppointmentStatus> CHECKED_IN_STATUSES =
            EnumSet.of(AppointmentStatus.CHECKED_IN);
    private static final Set<LeaveStatus> ACTIVE_LEAVE_STATUSES =
            EnumSet.of(LeaveStatus.PENDING, LeaveStatus.APPROVED);
    private static final Sort LEAVE_SORT = Sort.by(
            Sort.Order.desc("startDateTime"),
            Sort.Order.desc("createdAt")
    );

    private final DoctorLeaveRepository doctorLeaveRepository;
    private final DoctorRepository doctorRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final AppointmentRepository appointmentRepository;
    private final UserRepository userRepository;
    private final LeaveNotificationService leaveNotificationService;
    private final SystemAuditService systemAuditService;
    private final Clock clinicClock;

    @Transactional(readOnly = true)
    public List<DoctorLeaveResponse> listLeaves(
            Long doctorId,
            LeaveStatus status,
            LeaveType leaveType,
            LocalDate fromDate,
            LocalDate toDate,
            Long actorUserId,
            Role actorRole
    ) {
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_RANGE",
                    "Ngày kết thúc (toDate) phải lớn hơn hoặc bằng ngày bắt đầu (fromDate)"
            );
        }

        Long effectiveDoctorId = doctorId;
        if (actorRole == Role.DOCTOR) {
            Doctor ownDoctor = doctorRepository.findWithDetailsByUserId(actorUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ bác sĩ tương ứng với tài khoản"));
            effectiveDoctorId = ownDoctor.getId();
        }

        LocalDateTime fromDateTime = fromDate != null ? fromDate.atStartOfDay() : null;
        LocalDateTime toDateTimeExclusive = toDate != null ? toDate.plusDays(1).atStartOfDay() : null;

        Long finalDoctorId = effectiveDoctorId;
        Specification<DoctorLeave> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (finalDoctorId != null) {
                predicates.add(cb.equal(root.get("doctor").get("id"), finalDoctorId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (leaveType != null) {
                predicates.add(cb.equal(root.get("leaveType"), leaveType));
            }
            if (fromDateTime != null) {
                predicates.add(cb.greaterThan(root.get("endDateTime"), fromDateTime));
            }
            if (toDateTimeExclusive != null) {
                predicates.add(cb.lessThan(root.get("startDateTime"), toDateTimeExclusive));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        List<DoctorLeave> leaves = doctorLeaveRepository.findAll(spec, LEAVE_SORT);
        if (leaves.isEmpty()) {
            return List.of();
        }

        // Batch-load slots per doctor and affected appointments to eliminate 2N+1 queries
        Map<Long, LocalDate> minDateByDoctor = new HashMap<>();
        Map<Long, LocalDate> maxDateByDoctor = new HashMap<>();
        for (DoctorLeave leave : leaves) {
            if (leave.getStatus() == LeaveStatus.REJECTED) {
                continue;
            }
            Long docId = leave.getDoctor().getId();
            LocalDate startD = leave.getStartDateTime().toLocalDate();
            LocalDate endD = leave.getEndDateTime().toLocalDate();
            minDateByDoctor.merge(docId, startD, (a, b) -> a.isBefore(b) ? a : b);
            maxDateByDoctor.merge(docId, endD, (a, b) -> a.isAfter(b) ? a : b);
        }

        Map<Long, List<TimeSlot>> slotsByDoctor = new HashMap<>();
        for (Long docId : minDateByDoctor.keySet()) {
            slotsByDoctor.put(
                    docId,
                    timeSlotRepository.findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(
                            docId,
                            minDateByDoctor.get(docId),
                            maxDateByDoctor.get(docId)
                    )
            );
        }

        Map<Long, List<TimeSlot>> overlappingByLeaveId = new LinkedHashMap<>();
        Set<Long> allSlotIds = new HashSet<>();
        for (DoctorLeave leave : leaves) {
            if (leave.getStatus() == LeaveStatus.REJECTED) {
                overlappingByLeaveId.put(leave.getId(), List.of());
                continue;
            }
            List<TimeSlot> docSlots = slotsByDoctor.getOrDefault(leave.getDoctor().getId(), List.of());
            List<TimeSlot> matching = filterOverlappingSlots(docSlots, leave.getStartDateTime(), leave.getEndDateTime());
            overlappingByLeaveId.put(leave.getId(), matching);
            for (TimeSlot slot : matching) {
                allSlotIds.add(slot.getId());
            }
        }

        Map<Long, List<Appointment>> appointmentsBySlotId = new HashMap<>();
        if (!allSlotIds.isEmpty()) {
            List<Appointment> allAffected = appointmentRepository.findByTimeSlotIdsAndStatuses(allSlotIds, AFFECTED_STATUSES);
            for (Appointment appt : allAffected) {
                appointmentsBySlotId
                        .computeIfAbsent(appt.getTimeSlot().getId(), ignored -> new ArrayList<>())
                        .add(appt);
            }
        }

        List<DoctorLeaveResponse> responses = new ArrayList<>(leaves.size());
        for (DoctorLeave leave : leaves) {
            if (leave.getStatus() == LeaveStatus.REJECTED) {
                responses.add(toResponse(leave, List.of(), 0));
                continue;
            }
            List<TimeSlot> matchingSlots = overlappingByLeaveId.getOrDefault(leave.getId(), List.of());
            List<Appointment> affected = new ArrayList<>();
            for (TimeSlot slot : matchingSlots) {
                affected.addAll(appointmentsBySlotId.getOrDefault(slot.getId(), List.of()));
            }
            int blockedSlotCount = leave.getStatus() == LeaveStatus.APPROVED
                    ? (int) matchingSlots.stream().filter(s -> s.getStatus() == TimeSlotStatus.BLOCKED).count()
                    : 0;
            responses.add(toResponse(leave, affected, blockedSlotCount));
        }
        return responses;
    }

    @Transactional(readOnly = true)
    public DoctorLeaveResponse getLeaveById(Long leaveId, Long actorUserId, Role actorRole) {
        DoctorLeave leave = doctorLeaveRepository.findWithDetailsById(leaveId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch nghỉ với mã: " + leaveId));

        if (actorRole == Role.DOCTOR && !leave.getDoctor().getUser().getId().equals(actorUserId)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "Bác sĩ chỉ được xem lịch nghỉ của chính mình"
            );
        }
        return toResponseWithSnapshot(leave);
    }

    @Transactional(readOnly = true)
    public DoctorLeaveImpactPreviewResponse previewImpact(
            Long doctorId,
            LocalDateTime startDateTime,
            LocalDateTime endDateTime,
            Long actorUserId,
            Role actorRole
    ) {
        Doctor doctor = resolveTargetDoctor(doctorId, actorUserId, actorRole, false);
        validateTimeRange(startDateTime, endDateTime);

        List<TimeSlot> overlappingSlots = findOverlappingSlots(doctor.getId(), startDateTime, endDateTime);
        List<Long> slotIds = overlappingSlots.stream().map(TimeSlot::getId).toList();

        List<Appointment> affectedAppointments = slotIds.isEmpty()
                ? List.of()
                : appointmentRepository.findByTimeSlotIdsAndStatuses(slotIds, AFFECTED_STATUSES);

        List<Appointment> checkedInAppointments = slotIds.isEmpty()
                ? List.of()
                : appointmentRepository.findByTimeSlotIdsAndStatuses(slotIds, CHECKED_IN_STATUSES);

        return new DoctorLeaveImpactPreviewResponse(
                doctor.getId(),
                doctor.getUser().getFullName(),
                startDateTime,
                endDateTime,
                overlappingSlots.size(),
                affectedAppointments.size(),
                affectedAppointments.stream().map(Appointment::getId).toList(),
                affectedAppointments.stream().map(Appointment::getAppointmentCode).toList(),
                !checkedInAppointments.isEmpty(),
                checkedInAppointments.stream().map(Appointment::getAppointmentCode).toList()
        );
    }

    @Transactional
    public DoctorLeaveResponse createLeave(
            CreateDoctorLeaveRequest request,
            Long actorUserId,
            Role actorRole,
            String ipAddress
    ) {
        // Khóa bi quan hàng bác sĩ để chống tạo đồng thời lịch nghỉ chồng nhau hoặc chồng ca làm việc
        Doctor doctor = resolveTargetDoctor(request.doctorId(), actorUserId, actorRole, true);
        ensureDoctorActive(doctor);
        validateTimeRange(request.startDateTime(), request.endDateTime());

        String normalizedReason = request.reason().trim();
        if (normalizedReason.length() < 5 || normalizedReason.length() > 500) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REASON",
                    "Lý do nghỉ phải từ 5 đến 500 ký tự"
            );
        }

        List<DoctorLeave> overlappingLeaves = doctorLeaveRepository.findOverlappingLeaves(
                doctor.getId(),
                request.startDateTime(),
                request.endDateTime(),
                ACTIVE_LEAVE_STATUSES
        );
        if (!overlappingLeaves.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "LEAVE_OVERLAP",
                    "Bác sĩ đã có lịch nghỉ đang chờ duyệt hoặc đã duyệt trùng trong khoảng thời gian này"
            );
        }

        List<TimeSlot> overlappingSlots = findOverlappingSlots(
                doctor.getId(),
                request.startDateTime(),
                request.endDateTime()
        );
        List<Long> slotIds = overlappingSlots.stream().map(TimeSlot::getId).toList();
        ensureNoCheckedInAppointments(slotIds);

        List<Appointment> affectedAppointments = slotIds.isEmpty()
                ? List.of()
                : appointmentRepository.findByTimeSlotIdsAndStatuses(slotIds, AFFECTED_STATUSES);

        boolean autoApprove = actorRole == Role.ADMIN
                || (actorRole == Role.RECEPTIONIST && request.leaveType() == LeaveType.EMERGENCY);

        User actorUser = userRepository.findById(actorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản thực hiện thao tác"));

        DoctorLeave leave = DoctorLeave.builder()
                .doctor(doctor)
                .startDateTime(request.startDateTime())
                .endDateTime(request.endDateTime())
                .leaveType(request.leaveType())
                .reason(normalizedReason)
                .status(autoApprove ? LeaveStatus.APPROVED : LeaveStatus.PENDING)
                .approvedBy(autoApprove ? actorUser : null)
                .build();

        DoctorLeave savedLeave = doctorLeaveRepository.saveAndFlush(leave);

        int blockedSlotCount = 0;
        if (autoApprove) {
            AffectedAppointmentAction action = request.affectedAppointmentAction() != null
                    ? request.affectedAppointmentAction()
                    : AffectedAppointmentAction.MARK_REQUIRES_RESCHEDULE;
            blockedSlotCount = applyApprovedLeaveEffects(
                    savedLeave,
                    overlappingSlots,
                    affectedAppointments,
                    action,
                    actorUser
            );
        }

        systemAuditService.record(
                actorUser,
                autoApprove ? "CREATE_AND_APPROVE_DOCTOR_LEAVE" : "CREATE_DOCTOR_LEAVE_REQUEST",
                "doctor_leaves",
                String.valueOf(savedLeave.getId()),
                ipAddress,
                String.format(
                        "doctorId=%d, type=%s, status=%s, start=%s, end=%s, blockedSlots=%d, affectedAppointments=%d",
                        doctor.getId(),
                        savedLeave.getLeaveType(),
                        savedLeave.getStatus(),
                        savedLeave.getStartDateTime(),
                        savedLeave.getEndDateTime(),
                        blockedSlotCount,
                        affectedAppointments.size()
                )
        );

        return toResponse(savedLeave, affectedAppointments, blockedSlotCount);
    }

    @Transactional
    public DoctorLeaveResponse approveLeave(
            Long leaveId,
            ApproveDoctorLeaveRequest request,
            Long actorUserId,
            String ipAddress
    ) {
        DoctorLeave leave = doctorLeaveRepository.findWithDetailsById(leaveId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch nghỉ với mã: " + leaveId));

        if (leave.getStatus() != LeaveStatus.PENDING) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "LEAVE_ALREADY_PROCESSED",
                    "Yêu cầu lịch nghỉ này đã được xử lý trước đó (trạng thái hiện tại: " + leave.getStatus() + ")"
            );
        }

        // Khóa bi quan hàng bác sĩ trước khi duyệt để chống race condition với tạo lịch nghỉ/đặt lịch mới
        Doctor lockedDoctor = doctorRepository.findByIdForUpdate(leave.getDoctor().getId())
                .orElse(leave.getDoctor());
        ensureDoctorActive(lockedDoctor);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        if (!leave.getEndDateTime().isAfter(now)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PAST_LEAVE_NOT_ALLOWED",
                    "Không thể phê duyệt yêu cầu lịch nghỉ đã nằm hoàn toàn trong quá khứ"
            );
        }

        List<DoctorLeave> overlappingApproved = doctorLeaveRepository.findOverlappingLeaves(
                lockedDoctor.getId(),
                leave.getStartDateTime(),
                leave.getEndDateTime(),
                Set.of(LeaveStatus.APPROVED)
        );
        if (!overlappingApproved.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "LEAVE_OVERLAP",
                    "Bác sĩ đã có lịch nghỉ khác được duyệt trùng trong khoảng thời gian này"
            );
        }

        List<TimeSlot> overlappingSlots = findOverlappingSlots(
                lockedDoctor.getId(),
                leave.getStartDateTime(),
                leave.getEndDateTime()
        );
        List<Long> slotIds = overlappingSlots.stream().map(TimeSlot::getId).toList();
        ensureNoCheckedInAppointments(slotIds);

        List<Appointment> affectedAppointments = slotIds.isEmpty()
                ? List.of()
                : appointmentRepository.findByTimeSlotIdsAndStatuses(slotIds, AFFECTED_STATUSES);

        User approver = userRepository.findById(actorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản quản trị viên"));

        leave.setStatus(LeaveStatus.APPROVED);
        leave.setApprovedBy(approver);
        DoctorLeave savedLeave = doctorLeaveRepository.saveAndFlush(leave);

        AffectedAppointmentAction action = (request != null && request.affectedAppointmentAction() != null)
                ? request.affectedAppointmentAction()
                : AffectedAppointmentAction.MARK_REQUIRES_RESCHEDULE;

        int blockedSlotCount = applyApprovedLeaveEffects(
                savedLeave,
                overlappingSlots,
                affectedAppointments,
                action,
                approver
        );

        systemAuditService.record(
                approver,
                "APPROVE_DOCTOR_LEAVE",
                "doctor_leaves",
                String.valueOf(savedLeave.getId()),
                ipAddress,
                String.format(
                        "doctorId=%d, blockedSlots=%d, affectedAppointments=%d, action=%s",
                        savedLeave.getDoctor().getId(),
                        blockedSlotCount,
                        affectedAppointments.size(),
                        action
                )
        );

        return toResponse(savedLeave, affectedAppointments, blockedSlotCount);
    }

    @Transactional
    public DoctorLeaveResponse rejectLeave(Long leaveId, Long actorUserId, String ipAddress) {
        DoctorLeave leave = doctorLeaveRepository.findWithDetailsById(leaveId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch nghỉ với mã: " + leaveId));

        if (leave.getStatus() != LeaveStatus.PENDING) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "LEAVE_ALREADY_PROCESSED",
                    "Yêu cầu lịch nghỉ này đã được xử lý trước đó (trạng thái hiện tại: " + leave.getStatus() + ")"
            );
        }

        User reviewer = userRepository.findById(actorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản quản trị viên"));

        leave.setStatus(LeaveStatus.REJECTED);
        leave.setApprovedBy(reviewer);
        DoctorLeave savedLeave = doctorLeaveRepository.saveAndFlush(leave);

        systemAuditService.record(
                reviewer,
                "REJECT_DOCTOR_LEAVE",
                "doctor_leaves",
                String.valueOf(savedLeave.getId()),
                ipAddress,
                "doctorId=" + savedLeave.getDoctor().getId()
        );

        return toResponse(savedLeave, List.of(), 0);
    }

    private int applyApprovedLeaveEffects(
            DoctorLeave savedLeave,
            List<TimeSlot> overlappingSlots,
            List<Appointment> affectedAppointments,
            AffectedAppointmentAction action,
            User actorUser
    ) {
        LocalDateTime now = LocalDateTime.now(clinicClock);
        List<TimeSlot> slotsToBlock = overlappingSlots.stream()
                .filter(slot -> LocalDateTime.of(slot.getSlotDate(), slot.getEndTime()).isAfter(now))
                .toList();

        for (TimeSlot slot : slotsToBlock) {
            slot.setStatus(TimeSlotStatus.BLOCKED);
        }

        if (!affectedAppointments.isEmpty()) {
            if (action == AffectedAppointmentAction.CANCEL_APPOINTMENTS) {
                String cancelReason = buildCancelReason(savedLeave);
                for (Appointment appointment : affectedAppointments) {
                    appointment.setStatus(AppointmentStatus.CANCELLED);
                    appointment.setCancelReason(cancelReason);
                    appointment.setCancelledBy(actorUser);
                    appointment.setCancelledAt(now);
                    appointment.setRequiresReschedule(Boolean.FALSE);
                    TimeSlot slot = appointment.getTimeSlot();
                    if (slot.getBookedCount() != null && slot.getBookedCount() > 0) {
                        slot.setBookedCount(slot.getBookedCount() - 1);
                    }
                }
            } else {
                for (Appointment appointment : affectedAppointments) {
                    appointment.setRequiresReschedule(Boolean.TRUE);
                }
            }
            appointmentRepository.saveAllAndFlush(affectedAppointments);
        }

        if (!slotsToBlock.isEmpty()) {
            timeSlotRepository.saveAllAndFlush(slotsToBlock);
        }

        leaveNotificationService.notifyAffectedAppointments(savedLeave, affectedAppointments, action);
        return slotsToBlock.size();
    }

    private String buildCancelReason(DoctorLeave savedLeave) {
        String prefix = savedLeave.getLeaveType() == LeaveType.EMERGENCY
                ? "Bác sĩ nghỉ đột xuất: "
                : "Bác sĩ nghỉ phép: ";
        String raw = prefix + savedLeave.getReason();
        return raw.length() <= 500 ? raw : raw.substring(0, 500);
    }

    private Doctor resolveTargetDoctor(
            Long requestedDoctorId,
            Long actorUserId,
            Role actorRole,
            boolean lockForUpdate
    ) {
        if (actorRole == Role.DOCTOR) {
            Doctor ownDoctor = doctorRepository.findWithDetailsByUserId(actorUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ bác sĩ tương ứng với tài khoản"));
            if (requestedDoctorId != null && !requestedDoctorId.equals(ownDoctor.getId())) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "DOCTOR_CANNOT_MANAGE_OTHER_LEAVE",
                        "Bác sĩ chỉ được đăng ký lịch nghỉ cho chính mình"
                );
            }
            if (lockForUpdate) {
                return doctorRepository.findByIdForUpdate(ownDoctor.getId()).orElse(ownDoctor);
            }
            return ownDoctor;
        }
        if (requestedDoctorId == null) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DOCTOR_ID_REQUIRED",
                    "Vui lòng chọn bác sĩ cần đăng ký lịch nghỉ"
            );
        }
        if (lockForUpdate) {
            return doctorRepository.findByIdForUpdate(requestedDoctorId)
                    .or(() -> doctorRepository.findWithDetailsById(requestedDoctorId))
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy bác sĩ với mã: " + requestedDoctorId));
        }
        return doctorRepository.findWithDetailsById(requestedDoctorId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy bác sĩ với mã: " + requestedDoctorId));
    }

    private void ensureDoctorActive(Doctor doctor) {
        if (doctor.getStatus() != DoctorStatus.ACTIVE
                || doctor.getUser() == null
                || doctor.getUser().getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DOCTOR_INACTIVE",
                    "Chỉ có thể đăng ký hoặc duyệt lịch nghỉ cho bác sĩ đang ở trạng thái ACTIVE"
            );
        }
    }

    private void validateTimeRange(LocalDateTime startDateTime, LocalDateTime endDateTime) {
        if (startDateTime == null || endDateTime == null || !endDateTime.isAfter(startDateTime)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_LEAVE_TIME_RANGE",
                    "Thời điểm kết thúc nghỉ phải lớn hơn thời điểm bắt đầu"
            );
        }
        LocalDateTime now = LocalDateTime.now(clinicClock);
        if (!endDateTime.isAfter(now)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PAST_LEAVE_NOT_ALLOWED",
                    "Không thể đăng ký lịch nghỉ nằm hoàn toàn trong quá khứ"
            );
        }
        long days = ChronoUnit.DAYS.between(startDateTime.toLocalDate(), endDateTime.toLocalDate());
        if (days > MAX_LEAVE_RANGE_DAYS) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "LEAVE_RANGE_TOO_LONG",
                    "Khoảng thời gian nghỉ không được vượt quá " + MAX_LEAVE_RANGE_DAYS + " ngày"
            );
        }
    }

    private List<TimeSlot> findOverlappingSlots(Long doctorId, LocalDateTime startDateTime, LocalDateTime endDateTime) {
        List<TimeSlot> candidateSlots = timeSlotRepository
                .findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(
                        doctorId,
                        startDateTime.toLocalDate(),
                        endDateTime.toLocalDate()
                );
        return filterOverlappingSlots(candidateSlots, startDateTime, endDateTime);
    }

    private List<TimeSlot> filterOverlappingSlots(
            List<TimeSlot> candidateSlots,
            LocalDateTime startDateTime,
            LocalDateTime endDateTime
    ) {
        return candidateSlots.stream()
                .filter(slot -> {
                    LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
                    LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());
                    return slotStart.isBefore(endDateTime) && slotEnd.isAfter(startDateTime);
                })
                .toList();
    }

    private void ensureNoCheckedInAppointments(List<Long> slotIds) {
        if (slotIds.isEmpty()) {
            return;
        }
        List<Appointment> checkedInAppointments = appointmentRepository
                .findByTimeSlotIdsAndStatuses(slotIds, CHECKED_IN_STATUSES);
        if (!checkedInAppointments.isEmpty()) {
            String codes = checkedInAppointments.stream()
                    .map(Appointment::getAppointmentCode)
                    .collect(Collectors.joining(", "));
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SLOT_HAS_CHECKED_IN_APPOINTMENT",
                    "Không thể khóa khung giờ đang có lịch hẹn đã check-in / đang khám dở (" + codes + ")"
            );
        }
    }

    private DoctorLeaveResponse toResponseWithSnapshot(DoctorLeave leave) {
        if (leave.getStatus() == LeaveStatus.REJECTED) {
            return toResponse(leave, List.of(), 0);
        }
        List<TimeSlot> overlappingSlots = findOverlappingSlots(
                leave.getDoctor().getId(),
                leave.getStartDateTime(),
                leave.getEndDateTime()
        );
        List<Long> slotIds = overlappingSlots.stream().map(TimeSlot::getId).toList();
        List<Appointment> affectedAppointments = slotIds.isEmpty()
                ? List.of()
                : appointmentRepository.findByTimeSlotIdsAndStatuses(slotIds, AFFECTED_STATUSES);

        int blockedSlotCount = leave.getStatus() == LeaveStatus.APPROVED
                ? (int) overlappingSlots.stream().filter(s -> s.getStatus() == TimeSlotStatus.BLOCKED).count()
                : 0;

        return toResponse(leave, affectedAppointments, blockedSlotCount);
    }

    private DoctorLeaveResponse toResponse(
            DoctorLeave leave,
            List<Appointment> affectedAppointments,
            int blockedSlotCount
    ) {
        List<Long> affectedIds = affectedAppointments.stream().map(Appointment::getId).toList();
        List<String> affectedCodes = affectedAppointments.stream().map(Appointment::getAppointmentCode).toList();

        return new DoctorLeaveResponse(
                leave.getId(),
                leave.getDoctor().getId(),
                leave.getDoctor().getUser().getFullName(),
                leave.getDoctor().getSpecialty().getName(),
                leave.getLeaveType(),
                leave.getStartDateTime(),
                leave.getEndDateTime(),
                leave.getReason(),
                leave.getStatus(),
                affectedIds.size(),
                affectedIds,
                affectedCodes,
                blockedSlotCount,
                leave.getApprovedBy() != null ? leave.getApprovedBy().getId() : null,
                leave.getApprovedBy() != null ? leave.getApprovedBy().getFullName() : null,
                leave.getCreatedAt()
        );
    }
}
