package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.appointment.AppointmentResponse;
import com.clinic.booking.dto.appointment.CancelAppointmentRequest;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorStatus;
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
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task T18: Unit Tests cho FR-BOK-02 (xem danh sách/chi tiết chống IDOR, cờ canCancel/canReschedule)
 * và FR-BOK-03 / BR-11 / BR-14 (hủy lịch, chặn < 4h, giải phóng slot).
 */
@ExtendWith(MockitoExtension.class)
class AppointmentQueryAndCancelServiceTest {

    // Fixed clock: 2026-12-23 08:00:00 Asia/Ho_Chi_Minh
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final LocalDateTime NOW = LocalDateTime.of(TODAY, LocalTime.of(8, 0));
    private static final Instant FIXED_INSTANT = NOW.atZone(TimeConfig.CLINIC_ZONE).toInstant();

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private PatientRepository patientRepository;
    @Mock
    private DoctorRepository doctorRepository;
    @Mock
    private TimeSlotRepository timeSlotRepository;
    @Mock
    private DoctorLeaveRepository doctorLeaveRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private MedicalRecordRepository medicalRecordRepository;
    @Mock
    private AppointmentNotificationService appointmentNotificationService;
    @Mock
    private SystemAuditService systemAuditService;

    private AppointmentService appointmentService;

    private User patientAUser;
    private Patient patientA;
    private User patientBUser;
    private Patient patientB;
    private User doctorAUser;
    private Doctor doctorA;
    private User doctorBUser;
    private User receptionistUser;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_INSTANT, TimeConfig.CLINIC_ZONE);
        appointmentService = new AppointmentService(
                appointmentRepository,
                patientRepository,
                doctorRepository,
                timeSlotRepository,
                doctorLeaveRepository,
                userRepository,
                medicalRecordRepository,
                appointmentNotificationService,
                systemAuditService,
                new AppointmentStateMachine(),
                fixedClock
        );

        patientAUser = User.builder()
                .id(10L)
                .email("patientA@clinic.local")
                .fullName("Nguyễn Văn A")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();
        patientA = Patient.builder()
                .id(100L)
                .user(patientAUser)
                .patientCode("PAT-20261223-0001")
                .fullName("Nguyễn Văn A")
                .phone("0901111111")
                .build();

        patientBUser = User.builder()
                .id(11L)
                .email("patientB@clinic.local")
                .fullName("Trần Thị B")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();
        patientB = Patient.builder()
                .id(101L)
                .user(patientBUser)
                .patientCode("PAT-20261223-0002")
                .fullName("Trần Thị B")
                .phone("0902222222")
                .build();

        Specialty specialty = Specialty.builder()
                .id(1L)
                .code("NOI")
                .name("Nội tổng quát")
                .isActive(true)
                .build();

        doctorAUser = User.builder()
                .id(20L)
                .email("doctorA@clinic.local")
                .fullName("Lê Văn C")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();
        doctorA = Doctor.builder()
                .id(200L)
                .user(doctorAUser)
                .specialty(specialty)
                .title("BS.CKI")
                .roomNumber("P.101")
                .consultationFee(new BigDecimal("250000"))
                .status(DoctorStatus.ACTIVE)
                .build();

        doctorBUser = User.builder()
                .id(21L)
                .email("doctorB@clinic.local")
                .fullName("Phạm Văn D")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();

        receptionistUser = User.builder()
                .id(30L)
                .email("reception@clinic.local")
                .fullName("Lễ tân 1")
                .role(Role.RECEPTIONIST)
                .status(UserStatus.ACTIVE)
                .build();

        lenient().when(userRepository.findById(patientAUser.getId())).thenReturn(Optional.of(patientAUser));
        lenient().when(userRepository.findById(receptionistUser.getId())).thenReturn(Optional.of(receptionistUser));
        lenient().when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Appointment buildAppointment(
            Long id,
            Patient owner,
            Doctor assignedDoctor,
            LocalDate slotDate,
            LocalTime startTime,
            LocalTime endTime,
            AppointmentStatus status,
            TimeSlotStatus slotStatus,
            int bookedCount,
            int maxPatients
    ) {
        TimeSlot slot = TimeSlot.builder()
                .id(id + 1000)
                .doctor(assignedDoctor)
                .slotDate(slotDate)
                .startTime(startTime)
                .endTime(endTime)
                .status(slotStatus)
                .bookedCount(bookedCount)
                .maxPatients(maxPatients)
                .version(1L)
                .build();

        return Appointment.builder()
                .id(id)
                .appointmentCode("APT-20261223-" + String.format("%04d", id))
                .patient(owner)
                .doctor(assignedDoctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Đau đầu nhẹ")
                .rescheduleCount(0)
                .requiresReschedule(Boolean.FALSE)
                .build();
    }

    @Test
    @DisplayName("FR-BOK-02 AC-1: Lịch cách 10h có canCancel=true, canReschedule=true; lịch cách 2h có canCancel=false, canReschedule=false")
    @SuppressWarnings("unchecked")
    void getAppointments_patientFlagsComputedBy4HourRule() {
        // NOW = 08:00 -> 18:00 (cách 10h) và 10:00 (cách 2h)
        Appointment farAppt = buildAppointment(1L, patientA, doctorA, TODAY, LocalTime.of(18, 0), LocalTime.of(18, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);
        Appointment nearAppt = buildAppointment(2L, patientA, doctorA, TODAY, LocalTime.of(10, 0), LocalTime.of(10, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);

        when(patientRepository.findByUserId(patientAUser.getId())).thenReturn(Optional.of(patientA));
        when(appointmentRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(farAppt, nearAppt)));

        PageResponse<AppointmentResponse> page = appointmentService.getAppointments(
                patientAUser.getId(), Role.PATIENT, "UPCOMING", null, null, null, null, null, null, null, 0, 20
        );

        assertThat(page.content()).hasSize(2);
        AppointmentResponse farResp = page.content().get(0);
        AppointmentResponse nearResp = page.content().get(1);

        assertThat(farResp.canCancel()).isTrue();
        assertThat(farResp.canReschedule()).isTrue();
        assertThat(farResp.actionBlockedReason()).isNull();

        assertThat(nearResp.canCancel()).isFalse();
        assertThat(nearResp.canReschedule()).isFalse();
        assertThat(nearResp.actionBlockedReason()).contains("4 giờ");
    }

    @Test
    @DisplayName("FR-BOK-02: Lịch đã đổi 2 lần (rescheduleCount=2) vẫn hủy được nhưng canReschedule=false")
    void getAppointmentDetail_rescheduleLimitReached_canCancelTrueButCanRescheduleFalse() {
        Appointment appt = buildAppointment(3L, patientA, doctorA, TODAY.plusDays(1), LocalTime.of(9, 0), LocalTime.of(9, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);
        appt.setRescheduleCount(2);

        when(appointmentRepository.findWithDetailsById(3L)).thenReturn(Optional.of(appt));

        AppointmentResponse resp = appointmentService.getAppointmentDetail(3L, patientAUser.getId(), Role.PATIENT);

        assertThat(resp.canCancel()).isTrue();
        assertThat(resp.canReschedule()).isFalse();
        assertThat(resp.actionBlockedReason()).contains("2 lần");
    }

    @Test
    @DisplayName("FR-BOK-02 AC-2: Chống IDOR - Bệnh nhân A xem chi tiết lịch của Bệnh nhân B -> 403 Forbidden")
    void getAppointmentDetail_patientViewsAnotherPatientsAppointment_throws403() {
        Appointment patientBAppt = buildAppointment(4L, patientB, doctorA, TODAY.plusDays(1), LocalTime.of(9, 0), LocalTime.of(9, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);
        when(appointmentRepository.findWithDetailsById(4L)).thenReturn(Optional.of(patientBAppt));

        assertThatThrownBy(() -> appointmentService.getAppointmentDetail(4L, patientAUser.getId(), Role.PATIENT))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCESS_DENIED");
                });
    }

    @Test
    @DisplayName("Chống IDOR: Bác sĩ B xem chi tiết lịch phân công cho Bác sĩ A -> 403 Forbidden")
    void getAppointmentDetail_doctorViewsAnotherDoctorsAppointment_throws403() {
        Appointment doctorAAppt = buildAppointment(5L, patientA, doctorA, TODAY.plusDays(1), LocalTime.of(9, 0), LocalTime.of(9, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);
        when(appointmentRepository.findWithDetailsById(5L)).thenReturn(Optional.of(doctorAAppt));

        assertThatThrownBy(() -> appointmentService.getAppointmentDetail(5L, doctorBUser.getId(), Role.DOCTOR))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCESS_DENIED");
                });
    }

    @Test
    @DisplayName("Validation: fromDate > toDate hoặc tab không hợp lệ -> 400 Bad Request")
    void getAppointments_invalidFilters_throws400() {
        assertThatThrownBy(() -> appointmentService.getAppointments(
                patientAUser.getId(), Role.PATIENT, null, null, null,
                TODAY.plusDays(5), TODAY.plusDays(1), null, null, null, 0, 20
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_DATE_RANGE"));

        assertThatThrownBy(() -> appointmentService.getAppointments(
                patientAUser.getId(), Role.PATIENT, "INVALID_TAB", null, null,
                null, null, null, null, null, 0, 20
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_TAB_FILTER"));
    }

    @Test
    @DisplayName("FR-BOK-03 AC-1: Bệnh nhân hủy lịch CONFIRMED đúng biên >= 4h giải phóng slot FULL -> AVAILABLE và gửi thông báo")
    void cancelAppointment_patientAtExact4HourBoundary_succeedsAndReleasesSlot() {
        // NOW = 08:00 -> slot 12:00 (đúng 4 giờ)
        Appointment appt = buildAppointment(10L, patientA, doctorA, TODAY, LocalTime.of(12, 0), LocalTime.of(12, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appt));

        AppointmentResponse resp = appointmentService.cancelAppointment(
                10L,
                new CancelAppointmentRequest("Bận công việc đột xuất"),
                patientAUser.getId(),
                Role.PATIENT,
                "127.0.0.1"
        );

        assertThat(resp.status()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(resp.cancelReason()).isEqualTo("Bận công việc đột xuất");
        assertThat(resp.cancelledBy()).isEqualTo(patientAUser.getId());
        assertThat(resp.cancelledAt()).isEqualTo(NOW);
        assertThat(resp.canCancel()).isFalse();
        assertThat(resp.canReschedule()).isFalse();

        assertThat(appt.getTimeSlot().getBookedCount()).isZero();
        assertThat(appt.getTimeSlot().getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);

        verify(appointmentNotificationService).notifyAppointmentCancelled(appt, AppointmentStatus.CONFIRMED, Role.PATIENT);
        verify(systemAuditService).record(eq(patientAUser), eq("APPOINTMENT_CANCELLED"), eq("Appointment"), eq("10"), eq("127.0.0.1"), any());
    }

    @Test
    @DisplayName("FR-BOK-03 AC-2 (TC-09): Bệnh nhân hủy lịch khi còn < 4 giờ (3h59m) -> 400 CANCEL_DEADLINE_EXCEEDED")
    void cancelAppointment_patientUnder4Hours_throws400AndDoesNotModifySlot() {
        // NOW = 08:00 -> slot 11:59 (còn 3h59m)
        Appointment appt = buildAppointment(11L, patientA, doctorA, TODAY, LocalTime.of(11, 59), LocalTime.of(12, 29),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);
        when(appointmentRepository.findWithDetailsById(11L)).thenReturn(Optional.of(appt));

        assertThatThrownBy(() -> appointmentService.cancelAppointment(
                11L,
                new CancelAppointmentRequest("Muốn hủy sát giờ khám"),
                patientAUser.getId(),
                Role.PATIENT,
                "127.0.0.1"
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("CANCEL_DEADLINE_EXCEEDED");
                    assertThat(be.getMessage()).contains("4 giờ");
                });

        assertThat(appt.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(appt.getTimeSlot().getBookedCount()).isEqualTo(1);
        assertThat(appt.getTimeSlot().getStatus()).isEqualTo(TimeSlotStatus.FULL);
        verify(timeSlotRepository, never()).saveAndFlush(any());
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("FR-BOK-03 A1: Lễ tân hủy lịch trong vòng < 4 giờ trước giờ khám -> thành công và ghi cancelledBy = RC")
    void cancelAppointment_receptionistUnder4Hours_succeeds() {
        // NOW = 08:00 -> slot 09:00 (còn 1 giờ)
        Appointment appt = buildAppointment(12L, patientA, doctorA, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);
        when(appointmentRepository.findWithDetailsById(12L)).thenReturn(Optional.of(appt));

        AppointmentResponse resp = appointmentService.cancelAppointment(
                12L,
                new CancelAppointmentRequest("Bệnh nhân gọi hotline báo hủy"),
                receptionistUser.getId(),
                Role.RECEPTIONIST,
                "127.0.0.1"
        );

        assertThat(resp.status()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(resp.cancelledBy()).isEqualTo(receptionistUser.getId());
        assertThat(resp.cancelledAt()).isEqualTo(NOW);
        assertThat(appt.getTimeSlot().getBookedCount()).isZero();
        assertThat(appt.getTimeSlot().getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
    }

    @Test
    @DisplayName("Hủy lịch trên slot đang BLOCKED: giảm bookedCount nhưng giữ nguyên trạng thái BLOCKED")
    void cancelAppointment_blockedSlot_decrementsBookedCountButKeepsBlockedStatus() {
        Appointment appt = buildAppointment(13L, patientA, doctorA, TODAY.plusDays(1), LocalTime.of(10, 0), LocalTime.of(10, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.BLOCKED, 1, 1);
        when(appointmentRepository.findWithDetailsById(13L)).thenReturn(Optional.of(appt));

        appointmentService.cancelAppointment(
                13L,
                new CancelAppointmentRequest("Hủy lịch do bác sĩ nghỉ đột xuất"),
                patientAUser.getId(),
                Role.PATIENT,
                "127.0.0.1"
        );

        assertThat(appt.getTimeSlot().getBookedCount()).isZero();
        assertThat(appt.getTimeSlot().getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
    }

    @ParameterizedTest
    @EnumSource(value = AppointmentStatus.class, names = {"CHECKED_IN", "COMPLETED", "NO_SHOW", "CANCELLED", "REJECTED"})
    @DisplayName("BR-14: Từ chối hủy lịch đang ở trạng thái không hợp lệ -> 400 INVALID_STATUS_TRANSITION")
    void cancelAppointment_invalidStatus_throws400(AppointmentStatus invalidStatus) {
        Appointment appt = buildAppointment(14L, patientA, doctorA, TODAY.plusDays(1), LocalTime.of(10, 0), LocalTime.of(10, 30),
                invalidStatus, TimeSlotStatus.FULL, 1, 1);
        when(appointmentRepository.findWithDetailsById(14L)).thenReturn(Optional.of(appt));

        assertThatThrownBy(() -> appointmentService.cancelAppointment(
                14L,
                new CancelAppointmentRequest("Lý do hủy lịch hợp lệ"),
                receptionistUser.getId(),
                Role.RECEPTIONIST,
                "127.0.0.1"
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_STATUS_TRANSITION");
                });
    }

    @Test
    @DisplayName("Chống IDOR khi hủy: Bệnh nhân A cố hủy lịch của Bệnh nhân B -> 403 Forbidden")
    void cancelAppointment_patientCancelsAnotherPatientsAppointment_throws403() {
        Appointment patientBAppt = buildAppointment(15L, patientB, doctorA, TODAY.plusDays(1), LocalTime.of(10, 0), LocalTime.of(10, 30),
                AppointmentStatus.PENDING, TimeSlotStatus.FULL, 1, 1);
        when(appointmentRepository.findWithDetailsById(15L)).thenReturn(Optional.of(patientBAppt));

        assertThatThrownBy(() -> appointmentService.cancelAppointment(
                15L,
                new CancelAppointmentRequest("Cố tình hủy lịch người khác"),
                patientAUser.getId(),
                Role.PATIENT,
                "127.0.0.1"
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCESS_DENIED");
                });
    }

    @Test
    @DisplayName("RBAC: Bác sĩ hoặc Admin gọi hủy lịch -> 403 ACCESS_DENIED")
    void cancelAppointment_doctorOrAdminRole_throws403() {
        assertThatThrownBy(() -> appointmentService.cancelAppointment(
                16L,
                new CancelAppointmentRequest("Bác sĩ không được gọi API hủy"),
                doctorAUser.getId(),
                Role.DOCTOR,
                "127.0.0.1"
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("T24 [BR-11 & BR-13 biên]: Bệnh nhân hủy < 4h khi requiresReschedule=true được miễn trừ và tắt cờ requiresReschedule")
    void cancelAppointment_patientUnder4HoursWithRequiresRescheduleExemption_succeeds() {
        // NOW = 08:00 -> slot 09:00 (chỉ còn 1 giờ < 4h), nhưng bác sĩ nghỉ đột xuất (requiresReschedule=true)
        Appointment appt = buildAppointment(17L, patientA, doctorA, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.BLOCKED, 1, 1);
        appt.setRequiresReschedule(Boolean.TRUE);
        when(appointmentRepository.findWithDetailsById(17L)).thenReturn(Optional.of(appt));

        AppointmentResponse resp = appointmentService.cancelAppointment(
                17L,
                new CancelAppointmentRequest("Hủy do bác sĩ nghỉ đột xuất"),
                patientAUser.getId(),
                Role.PATIENT,
                "127.0.0.1"
        );

        assertThat(resp.status()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(resp.requiresReschedule()).isFalse();
        assertThat(appt.getTimeSlot().getBookedCount()).isZero();
        assertThat(appt.getTimeSlot().getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
    }

    @Test
    @DisplayName("T24 [BR-11 biên]: Lễ tân hủy lịch trên slot đã qua giờ kết thúc -> giảm bookedCount nhưng không mở lại AVAILABLE; maxPatients=2 giảm về 1 mở AVAILABLE")
    void cancelAppointment_pastSlotDoesNotReopenAndMultiCapacitySlotReopens() {
        // Slot đã kết thúc lúc 08:00 (NOW = 08:00)
        Appointment pastAppt = buildAppointment(18L, patientA, doctorA, TODAY, LocalTime.of(7, 30), LocalTime.of(8, 0),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 1, 1);
        when(appointmentRepository.findWithDetailsById(18L)).thenReturn(Optional.of(pastAppt));

        appointmentService.cancelAppointment(
                18L,
                new CancelAppointmentRequest("Khách báo không đến được"),
                receptionistUser.getId(),
                Role.RECEPTIONIST,
                "127.0.0.1"
        );
        assertThat(pastAppt.getTimeSlot().getBookedCount()).isZero();
        assertThat(pastAppt.getTimeSlot().getStatus()).isEqualTo(TimeSlotStatus.FULL);

        // Slot maxPatients=2, bookedCount=2 -> hủy 1 còn 1 và chuyển lại AVAILABLE
        Appointment sharedSlotAppt = buildAppointment(19L, patientA, doctorA, TODAY.plusDays(1), LocalTime.of(9, 0), LocalTime.of(9, 30),
                AppointmentStatus.CONFIRMED, TimeSlotStatus.FULL, 2, 2);
        when(appointmentRepository.findWithDetailsById(19L)).thenReturn(Optional.of(sharedSlotAppt));

        appointmentService.cancelAppointment(
                19L,
                new CancelAppointmentRequest("12345"),
                patientAUser.getId(),
                Role.PATIENT,
                "127.0.0.1"
        );
        assertThat(sharedSlotAppt.getTimeSlot().getBookedCount()).isEqualTo(1);
        assertThat(sharedSlotAppt.getTimeSlot().getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
    }

    @Test
    @DisplayName("T24 [FR-BOK-03 biên]: cancelReason sau trim < 5 hoặc > 500 ký tự bị từ chối 400 INVALID_CANCEL_REASON")
    void cancelAppointment_reasonLengthBoundaries_rejected() {
        assertThatThrownBy(() -> appointmentService.cancelAppointment(
                20L,
                new CancelAppointmentRequest("   abcd   "),
                patientAUser.getId(),
                Role.PATIENT,
                "127.0.0.1"
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_CANCEL_REASON"));

        assertThatThrownBy(() -> appointmentService.cancelAppointment(
                20L,
                new CancelAppointmentRequest("x".repeat(501)),
                patientAUser.getId(),
                Role.PATIENT,
                "127.0.0.1"
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_CANCEL_REASON"));
    }
}
