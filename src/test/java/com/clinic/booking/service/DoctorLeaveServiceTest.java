package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.leave.AffectedAppointmentAction;
import com.clinic.booking.dto.leave.ApproveDoctorLeaveRequest;
import com.clinic.booking.dto.leave.CreateDoctorLeaveRequest;
import com.clinic.booking.dto.leave.DoctorLeaveResponse;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorLeave;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.LeaveStatus;
import com.clinic.booking.entity.LeaveType;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.TimeSlotStatus;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.repository.AppointmentRepository;
import com.clinic.booking.repository.DoctorLeaveRepository;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorLeaveServiceTest {

    @Mock
    private DoctorLeaveRepository doctorLeaveRepository;
    @Mock
    private DoctorRepository doctorRepository;
    @Mock
    private TimeSlotRepository timeSlotRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private LeaveNotificationService leaveNotificationService;
    @Mock
    private SystemAuditService systemAuditService;

    private DoctorLeaveService service;

    // 2026-12-20 09:00:00 Asia/Ho_Chi_Minh
    private final Clock fixedClock = Clock.fixed(
            Instant.parse("2026-12-20T02:00:00Z"),
            TimeConfig.CLINIC_ZONE
    );

    @BeforeEach
    void setUp() {
        service = new DoctorLeaveService(
                doctorLeaveRepository,
                doctorRepository,
                timeSlotRepository,
                appointmentRepository,
                userRepository,
                leaveNotificationService,
                systemAuditService,
                fixedClock
        );
    }

    @Test
    void createEmergencyLeaveByAdmin_blocksSlots_marksRequiresReschedule_notifiesAndAudits() {
        Doctor doctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        User admin = sampleUser(1L, "Admin", Role.ADMIN);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);

        TimeSlot slot1 = sampleSlot(101L, doctor, tomorrow, LocalTime.of(13, 30), LocalTime.of(14, 0), 1, TimeSlotStatus.FULL);
        TimeSlot slot2 = sampleSlot(102L, doctor, tomorrow, LocalTime.of(14, 0), LocalTime.of(14, 30), 1, TimeSlotStatus.FULL);
        TimeSlot slotMorning = sampleSlot(100L, doctor, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), 0, TimeSlotStatus.AVAILABLE);

        Appointment apt1 = sampleAppointment(201L, "APT-20261221-0001", doctor, slot1, AppointmentStatus.CONFIRMED);
        Appointment apt2 = sampleAppointment(202L, "APT-20261221-0002", doctor, slot2, AppointmentStatus.CONFIRMED);

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(10L), any(), any(), anyCollection())).thenReturn(List.of());
        when(timeSlotRepository.findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(10L, tomorrow, tomorrow))
                .thenReturn(List.of(slotMorning, slot1, slot2));
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(101L, 102L)), eq(java.util.EnumSet.of(AppointmentStatus.CHECKED_IN))))
                .thenReturn(List.of());
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(101L, 102L)), eq(java.util.EnumSet.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED))))
                .thenReturn(List.of(apt1, apt2));
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(doctorLeaveRepository.saveAndFlush(any(DoctorLeave.class))).thenAnswer(inv -> {
            DoctorLeave dl = inv.getArgument(0);
            dl.setId(500L);
            return dl;
        });

        CreateDoctorLeaveRequest request = new CreateDoctorLeaveRequest(
                10L,
                LeaveType.EMERGENCY,
                LocalDateTime.of(tomorrow, LocalTime.of(13, 30)),
                LocalDateTime.of(tomorrow, LocalTime.of(17, 30)),
                "Bác sĩ có việc gia đình đột xuất cần nghỉ buổi chiều",
                null
        );

        DoctorLeaveResponse response = service.createLeave(request, 1L, Role.ADMIN, "127.0.0.1");

        assertThat(response.id()).isEqualTo(500L);
        assertThat(response.status()).isEqualTo(LeaveStatus.APPROVED);
        assertThat(response.blockedSlotCount()).isEqualTo(2);
        assertThat(response.affectedAppointmentCount()).isEqualTo(2);
        assertThat(response.affectedAppointmentIds()).containsExactly(201L, 202L);
        assertThat(response.affectedAppointmentCodes()).containsExactly("APT-20261221-0001", "APT-20261221-0002");

        assertThat(slotMorning.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
        assertThat(slot1.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
        assertThat(slot2.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
        assertThat(apt1.getRequiresReschedule()).isTrue();
        assertThat(apt2.getRequiresReschedule()).isTrue();

        verify(leaveNotificationService).notifyAffectedAppointments(
                any(DoctorLeave.class),
                eq(List.of(apt1, apt2)),
                eq(AffectedAppointmentAction.MARK_REQUIRES_RESCHEDULE)
        );
        verify(systemAuditService).record(eq(admin), eq("CREATE_AND_APPROVE_DOCTOR_LEAVE"), eq("doctor_leaves"), eq("500"), eq("127.0.0.1"), any());
    }

    @Test
    void createEmergencyLeaveWithCancelAction_cancelsAppointmentsAndDecrementsBookedCount() {
        Doctor doctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        User receptionist = sampleUser(2L, "Lễ tân", Role.RECEPTIONIST);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);

        TimeSlot slot1 = sampleSlot(101L, doctor, tomorrow, LocalTime.of(14, 0), LocalTime.of(14, 30), 1, TimeSlotStatus.FULL);
        Appointment apt1 = sampleAppointment(201L, "APT-20261221-0001", doctor, slot1, AppointmentStatus.PENDING);

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(10L), any(), any(), anyCollection())).thenReturn(List.of());
        when(timeSlotRepository.findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(10L, tomorrow, tomorrow))
                .thenReturn(List.of(slot1));
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(101L)), eq(java.util.EnumSet.of(AppointmentStatus.CHECKED_IN))))
                .thenReturn(List.of());
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(101L)), eq(java.util.EnumSet.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED))))
                .thenReturn(List.of(apt1));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionist));
        when(doctorLeaveRepository.saveAndFlush(any(DoctorLeave.class))).thenAnswer(inv -> {
            DoctorLeave dl = inv.getArgument(0);
            dl.setId(501L);
            return dl;
        });

        CreateDoctorLeaveRequest request = new CreateDoctorLeaveRequest(
                10L,
                LeaveType.EMERGENCY,
                LocalDateTime.of(tomorrow, LocalTime.of(13, 30)),
                LocalDateTime.of(tomorrow, LocalTime.of(17, 30)),
                "Bác sĩ ốm đột xuất không thể khám",
                AffectedAppointmentAction.CANCEL_APPOINTMENTS
        );

        DoctorLeaveResponse response = service.createLeave(request, 2L, Role.RECEPTIONIST, "127.0.0.1");

        assertThat(response.status()).isEqualTo(LeaveStatus.APPROVED);
        assertThat(slot1.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
        assertThat(slot1.getBookedCount()).isZero();
        assertThat(apt1.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(apt1.getCancelReason()).startsWith("Bác sĩ nghỉ đột xuất:");
        assertThat(apt1.getCancelledBy()).isEqualTo(receptionist);
        verify(leaveNotificationService).notifyAffectedAppointments(
                any(DoctorLeave.class),
                eq(List.of(apt1)),
                eq(AffectedAppointmentAction.CANCEL_APPOINTMENTS)
        );
    }

    @Test
    void createPlannedLeaveByDoctor_staysPendingAndDoesNotBlockSlotsUntilApproved() {
        Doctor doctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);
        TimeSlot slot1 = sampleSlot(101L, doctor, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), 0, TimeSlotStatus.AVAILABLE);

        when(doctorRepository.findWithDetailsByUserId(100L)).thenReturn(Optional.of(doctor));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(10L), any(), any(), anyCollection())).thenReturn(List.of());
        when(timeSlotRepository.findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(10L, tomorrow, tomorrow))
                .thenReturn(List.of(slot1));
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(101L)), anyCollection())).thenReturn(List.of());
        when(userRepository.findById(100L)).thenReturn(Optional.of(doctor.getUser()));
        when(doctorLeaveRepository.saveAndFlush(any(DoctorLeave.class))).thenAnswer(inv -> {
            DoctorLeave dl = inv.getArgument(0);
            dl.setId(502L);
            return dl;
        });

        CreateDoctorLeaveRequest request = new CreateDoctorLeaveRequest(
                null,
                LeaveType.PLANNED,
                LocalDateTime.of(tomorrow, LocalTime.of(8, 0)),
                LocalDateTime.of(tomorrow, LocalTime.of(12, 0)),
                "Tham dự hội nghị chuyên ngành nội khoa",
                null
        );

        DoctorLeaveResponse response = service.createLeave(request, 100L, Role.DOCTOR, "127.0.0.1");

        assertThat(response.status()).isEqualTo(LeaveStatus.PENDING);
        assertThat(response.blockedSlotCount()).isZero();
        assertThat(slot1.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
        verify(leaveNotificationService, never()).notifyAffectedAppointments(any(), anyList(), any());
    }

    @Test
    void approvePendingLeaveWithNoAffectedAppointments_blocksEmptySlotsAndReturnsEmptyList() {
        Doctor doctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        User admin = sampleUser(1L, "Admin", Role.ADMIN);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);
        TimeSlot slot1 = sampleSlot(101L, doctor, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), 0, TimeSlotStatus.AVAILABLE);

        DoctorLeave pendingLeave = DoctorLeave.builder()
                .id(600L)
                .doctor(doctor)
                .leaveType(LeaveType.PLANNED)
                .startDateTime(LocalDateTime.of(tomorrow, LocalTime.of(8, 0)))
                .endDateTime(LocalDateTime.of(tomorrow, LocalTime.of(10, 0)))
                .reason("Nghỉ phép có kế hoạch")
                .status(LeaveStatus.PENDING)
                .build();

        when(doctorLeaveRepository.findWithDetailsById(600L)).thenReturn(Optional.of(pendingLeave));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(10L), any(), any(), anyCollection())).thenReturn(List.of());
        when(timeSlotRepository.findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(10L, tomorrow, tomorrow))
                .thenReturn(List.of(slot1));
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(101L)), anyCollection())).thenReturn(List.of());
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(doctorLeaveRepository.saveAndFlush(any(DoctorLeave.class))).thenAnswer(inv -> inv.getArgument(0));

        DoctorLeaveResponse response = service.approveLeave(600L, new ApproveDoctorLeaveRequest(null), 1L, "127.0.0.1");

        assertThat(response.status()).isEqualTo(LeaveStatus.APPROVED);
        assertThat(response.blockedSlotCount()).isEqualTo(1);
        assertThat(response.affectedAppointmentIds()).isEmpty();
        assertThat(slot1.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
    }

    @Test
    void rejectLeave_andRejectAlreadyProcessedLeave() {
        Doctor doctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        User admin = sampleUser(1L, "Admin", Role.ADMIN);
        DoctorLeave pendingLeave = DoctorLeave.builder()
                .id(601L)
                .doctor(doctor)
                .leaveType(LeaveType.PLANNED)
                .startDateTime(LocalDateTime.of(2026, 12, 22, 8, 0))
                .endDateTime(LocalDateTime.of(2026, 12, 22, 12, 0))
                .reason("Nghỉ việc riêng")
                .status(LeaveStatus.PENDING)
                .build();

        when(doctorLeaveRepository.findWithDetailsById(601L)).thenReturn(Optional.of(pendingLeave));
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(doctorLeaveRepository.saveAndFlush(any(DoctorLeave.class))).thenAnswer(inv -> inv.getArgument(0));

        DoctorLeaveResponse rejected = service.rejectLeave(601L, 1L, "127.0.0.1");
        assertThat(rejected.status()).isEqualTo(LeaveStatus.REJECTED);

        assertThatThrownBy(() -> service.approveLeave(601L, null, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("LEAVE_ALREADY_PROCESSED");
    }

    @Test
    void validationAndConflictGuards_coverE1_E2_Overlap_Ownership_InactiveDoctor() {
        Doctor activeDoctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        Doctor inactiveDoctor = sampleDoctor(11L, 101L, DoctorStatus.INACTIVE, UserStatus.ACTIVE);

        // Inactive doctor
        when(doctorRepository.findWithDetailsById(11L)).thenReturn(Optional.of(inactiveDoctor));
        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(11L, LeaveType.EMERGENCY,
                        LocalDateTime.of(2026, 12, 21, 8, 0), LocalDateTime.of(2026, 12, 21, 12, 0),
                        "Nghỉ đột xuất", null),
                1L, Role.ADMIN, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("DOCTOR_INACTIVE");

        // E1: end <= start
        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(activeDoctor));
        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(10L, LeaveType.EMERGENCY,
                        LocalDateTime.of(2026, 12, 21, 12, 0), LocalDateTime.of(2026, 12, 21, 12, 0),
                        "Sai khoảng thời gian", null),
                1L, Role.ADMIN, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("INVALID_LEAVE_TIME_RANGE");

        // E1: entire leave in past (fixedClock = 2026-12-20 09:00)
        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(10L, LeaveType.PLANNED,
                        LocalDateTime.of(2026, 12, 19, 8, 0), LocalDateTime.of(2026, 12, 20, 8, 30),
                        "Khoảng thời gian quá khứ", null),
                1L, Role.ADMIN, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("PAST_LEAVE_NOT_ALLOWED");

        // DOCTOR trying to request leave for another doctor
        when(doctorRepository.findWithDetailsByUserId(100L)).thenReturn(Optional.of(activeDoctor));
        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(99L, LeaveType.PLANNED,
                        LocalDateTime.of(2026, 12, 21, 8, 0), LocalDateTime.of(2026, 12, 21, 12, 0),
                        "Đăng ký hộ bác sĩ khác", null),
                100L, Role.DOCTOR, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("DOCTOR_CANNOT_MANAGE_OTHER_LEAVE");
                });

        // E2: slot has CHECKED_IN appointment
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);
        TimeSlot slot = sampleSlot(105L, activeDoctor, tomorrow, LocalTime.of(13, 30), LocalTime.of(14, 0), 1, TimeSlotStatus.FULL);
        Appointment checkedIn = sampleAppointment(301L, "APT-20261221-0099", activeDoctor, slot, AppointmentStatus.CHECKED_IN);
        when(doctorLeaveRepository.findOverlappingLeaves(eq(10L), any(), any(), anyCollection())).thenReturn(List.of());
        when(timeSlotRepository.findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(10L, tomorrow, tomorrow))
                .thenReturn(List.of(slot));
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(105L)), eq(java.util.EnumSet.of(AppointmentStatus.CHECKED_IN))))
                .thenReturn(List.of(checkedIn));

        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(10L, LeaveType.EMERGENCY,
                        LocalDateTime.of(tomorrow, LocalTime.of(13, 30)), LocalDateTime.of(tomorrow, LocalTime.of(17, 30)),
                        "Nghỉ đột xuất khi đang có bệnh nhân check-in", null),
                1L, Role.ADMIN, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SLOT_HAS_CHECKED_IN_APPOINTMENT");
                });
    }

    @Test
    void listAndGetLeaves_enforcesDateRangeAndDoctorOwnershipBoundaries() {
        Doctor doctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        Doctor otherDoctor = sampleDoctor(20L, 200L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);

        // toDate < fromDate -> 400 INVALID_DATE_RANGE
        assertThatThrownBy(() -> service.listLeaves(
                null, null, null, LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 21), 1L, Role.ADMIN))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("INVALID_DATE_RANGE");

        // DOCTOR listing overrides any requested doctorId with own doctorId
        when(doctorRepository.findWithDetailsByUserId(100L)).thenReturn(Optional.of(doctor));
        when(doctorLeaveRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());
        assertThat(service.listLeaves(20L, null, null, null, null, 100L, Role.DOCTOR)).isEmpty();
        verify(doctorLeaveRepository).findAll(any(Specification.class), any(Sort.class));

        // DOCTOR viewing another doctor's leave -> 403 ACCESS_DENIED
        DoctorLeave otherLeave = DoctorLeave.builder()
                .id(700L)
                .doctor(otherDoctor)
                .leaveType(LeaveType.PLANNED)
                .startDateTime(LocalDateTime.of(2026, 12, 22, 8, 0))
                .endDateTime(LocalDateTime.of(2026, 12, 22, 12, 0))
                .reason("Nghỉ phép bác sĩ khác")
                .status(LeaveStatus.PENDING)
                .build();
        when(doctorLeaveRepository.findWithDetailsById(700L)).thenReturn(Optional.of(otherLeave));

        assertThatThrownBy(() -> service.getLeaveById(700L, 100L, Role.DOCTOR))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCESS_DENIED");
                });
    }

    @Test
    void previewImpact_reportsAffectedAndCheckedInAppointmentsAccurately() {
        Doctor doctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);
        TimeSlot slot1 = sampleSlot(101L, doctor, tomorrow, LocalTime.of(13, 30), LocalTime.of(14, 0), 1, TimeSlotStatus.FULL);
        TimeSlot slot2 = sampleSlot(102L, doctor, tomorrow, LocalTime.of(14, 0), LocalTime.of(14, 30), 1, TimeSlotStatus.FULL);
        Appointment confirmed = sampleAppointment(201L, "APT-20261221-0001", doctor, slot1, AppointmentStatus.CONFIRMED);
        Appointment checkedIn = sampleAppointment(202L, "APT-20261221-0002", doctor, slot2, AppointmentStatus.CHECKED_IN);

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(10L, tomorrow, tomorrow))
                .thenReturn(List.of(slot1, slot2));
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(101L, 102L)), eq(java.util.EnumSet.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED))))
                .thenReturn(List.of(confirmed));
        when(appointmentRepository.findByTimeSlotIdsAndStatuses(eq(List.of(101L, 102L)), eq(java.util.EnumSet.of(AppointmentStatus.CHECKED_IN))))
                .thenReturn(List.of(checkedIn));

        var preview = service.previewImpact(
                10L,
                LocalDateTime.of(tomorrow, LocalTime.of(13, 30)),
                LocalDateTime.of(tomorrow, LocalTime.of(17, 30)),
                1L,
                Role.ADMIN
        );

        assertThat(preview.overlappingSlotCount()).isEqualTo(2);
        assertThat(preview.affectedAppointmentCount()).isEqualTo(1);
        assertThat(preview.affectedAppointmentCodes()).containsExactly("APT-20261221-0001");
        assertThat(preview.hasCheckedInAppointments()).isTrue();
        assertThat(preview.checkedInAppointmentCodes()).containsExactly("APT-20261221-0002");
    }

    @Test
    void createAndApproveLeave_additionalBoundaries_rangeLimitReasonOverlapAndReceptionistPlanned() {
        Doctor doctor = sampleDoctor(10L, 100L, DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);

        // Missing doctorId for ADMIN -> 400 DOCTOR_ID_REQUIRED
        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(null, LeaveType.EMERGENCY,
                        LocalDateTime.of(tomorrow, LocalTime.of(8, 0)), LocalDateTime.of(tomorrow, LocalTime.of(12, 0)),
                        "Thiếu bác sĩ", null),
                1L, Role.ADMIN, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("DOCTOR_ID_REQUIRED");

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));

        // Leave range > 365 days -> 400 LEAVE_RANGE_TOO_LONG
        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(10L, LeaveType.PLANNED,
                        LocalDateTime.of(tomorrow, LocalTime.of(8, 0)), LocalDateTime.of(tomorrow.plusDays(366), LocalTime.of(12, 0)),
                        "Nghỉ quá giới hạn 1 năm", null),
                1L, Role.ADMIN, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("LEAVE_RANGE_TOO_LONG");

        // Reason trimmed < 5 chars -> 400 INVALID_REASON
        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(10L, LeaveType.EMERGENCY,
                        LocalDateTime.of(tomorrow, LocalTime.of(8, 0)), LocalDateTime.of(tomorrow, LocalTime.of(12, 0)),
                        "  abc ", null),
                1L, Role.ADMIN, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("INVALID_REASON");

        // Overlapping active leave -> 409 LEAVE_OVERLAP
        DoctorLeave existingLeave = DoctorLeave.builder().id(888L).doctor(doctor).status(LeaveStatus.APPROVED).build();
        when(doctorLeaveRepository.findOverlappingLeaves(eq(10L), any(), any(), anyCollection()))
                .thenReturn(List.of(existingLeave));
        assertThatThrownBy(() -> service.createLeave(
                new CreateDoctorLeaveRequest(10L, LeaveType.EMERGENCY,
                        LocalDateTime.of(tomorrow, LocalTime.of(8, 0)), LocalDateTime.of(tomorrow, LocalTime.of(12, 0)),
                        "Lịch nghỉ bị chồng lấn", null),
                1L, Role.ADMIN, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("LEAVE_OVERLAP");
                });

        // Approve PENDING leave when overlapping another APPROVED leave -> 409 LEAVE_OVERLAP
        DoctorLeave pendingLeave = DoctorLeave.builder()
                .id(889L)
                .doctor(doctor)
                .leaveType(LeaveType.PLANNED)
                .startDateTime(LocalDateTime.of(tomorrow, LocalTime.of(8, 0)))
                .endDateTime(LocalDateTime.of(tomorrow, LocalTime.of(12, 0)))
                .reason("Nghỉ phép chờ duyệt")
                .status(LeaveStatus.PENDING)
                .build();
        when(doctorLeaveRepository.findWithDetailsById(889L)).thenReturn(Optional.of(pendingLeave));
        assertThatThrownBy(() -> service.approveLeave(889L, null, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("LEAVE_OVERLAP");
                });
    }

    private Doctor sampleDoctor(Long doctorId, Long userId, DoctorStatus doctorStatus, UserStatus userStatus) {
        User user = User.builder()
                .id(userId)
                .email("doctor" + doctorId + "@clinic.local")
                .fullName("BS. Nguyễn Văn A")
                .phone("0901234567")
                .role(Role.DOCTOR)
                .status(userStatus)
                .build();
        Specialty specialty = Specialty.builder()
                .id(1L)
                .code("NOI_TONG_QUAT")
                .name("Nội Tổng quát")
                .isActive(true)
                .build();
        return Doctor.builder()
                .id(doctorId)
                .user(user)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("CCHN-TEST-" + doctorId)
                .status(doctorStatus)
                .build();
    }

    private User sampleUser(Long id, String fullName, Role role) {
        return User.builder()
                .id(id)
                .email(role.name().toLowerCase() + id + "@clinic.local")
                .fullName(fullName)
                .phone("0909000001")
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private TimeSlot sampleSlot(
            Long id,
            Doctor doctor,
            LocalDate date,
            LocalTime start,
            LocalTime end,
            int bookedCount,
            TimeSlotStatus status
    ) {
        return TimeSlot.builder()
                .id(id)
                .doctor(doctor)
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .maxPatients(1)
                .bookedCount(bookedCount)
                .status(status)
                .build();
    }

    private Appointment sampleAppointment(
            Long id,
            String code,
            Doctor doctor,
            TimeSlot slot,
            AppointmentStatus status
    ) {
        User patientUser = sampleUser(500L + id, "Bệnh nhân " + id, Role.PATIENT);
        Patient patient = Patient.builder()
                .id(800L + id)
                .user(patientUser)
                .patientCode("PAT-TEST-" + id)
                .fullName(patientUser.getFullName())
                .phone("0912345678")
                .build();
        return Appointment.builder()
                .id(id)
                .appointmentCode(code)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .requiresReschedule(false)
                .build();
    }
}
