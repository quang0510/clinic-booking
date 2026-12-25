package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.appointment.AppointmentResponse;
import com.clinic.booking.dto.appointment.RejectAppointmentRequest;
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
import com.clinic.booking.exception.ResourceNotFoundException;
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
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task T20 (F08): Unit Tests cho API Lễ tân/Admin Xác nhận & Từ chối lịch khám PENDING
 * (FR-APT-01, BR-14).
 */
@ExtendWith(MockitoExtension.class)
class AppointmentConfirmRejectServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);
    private static final LocalDateTime NOW = LocalDateTime.of(TODAY, LocalTime.of(8, 30));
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

    private User receptionistUser;
    private User adminUser;
    private Patient patient;
    private Doctor doctor;
    private TimeSlot futureSlot;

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

        Specialty specialty = Specialty.builder()
                .id(1L)
                .code("INT")
                .name("Nội tổng quát")
                .isActive(true)
                .build();

        User patientUser = User.builder()
                .id(10L)
                .email("patient@clinic.local")
                .fullName("Nguyễn Văn A")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        patient = Patient.builder()
                .id(100L)
                .user(patientUser)
                .patientCode("PAT-20261224-0001")
                .fullName("Nguyễn Văn A")
                .phone("0901234567")
                .build();

        User doctorUser = User.builder()
                .id(20L)
                .email("doctor@clinic.local")
                .fullName("BS Trần Thị B")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();

        doctor = Doctor.builder()
                .id(200L)
                .user(doctorUser)
                .specialty(specialty)
                .title("BS.CKI")
                .roomNumber("P.102")
                .consultationFee(new BigDecimal("250000"))
                .status(DoctorStatus.ACTIVE)
                .build();

        receptionistUser = User.builder()
                .id(30L)
                .email("reception@clinic.local")
                .fullName("Lê Thị Lễ Tân")
                .role(Role.RECEPTIONIST)
                .status(UserStatus.ACTIVE)
                .build();

        adminUser = User.builder()
                .id(40L)
                .email("admin@clinic.local")
                .fullName("Quản trị viên")
                .role(Role.ADMIN)
                .status(UserStatus.ACTIVE)
                .build();

        futureSlot = TimeSlot.builder()
                .id(300L)
                .doctor(doctor)
                .slotDate(TODAY.plusDays(1))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .maxPatients(1)
                .bookedCount(1)
                .status(TimeSlotStatus.FULL)
                .version(1L)
                .build();
    }

    @Test
    @DisplayName("FR-APT-01 AC-1: Lễ tân xác nhận lịch PENDING -> CONFIRMED, lưu confirmedBy/confirmedAt, gửi thông báo & audit log")
    void receptionistConfirmsPendingAppointmentSuccessfully() {
        Appointment appointment = buildAppointment(1001L, AppointmentStatus.PENDING, futureSlot);

        when(appointmentRepository.findWithDetailsById(1001L)).thenReturn(Optional.of(appointment));
        when(userRepository.findById(receptionistUser.getId())).thenReturn(Optional.of(receptionistUser));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        AppointmentResponse response = appointmentService.confirmAppointment(
                1001L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"
        );

        assertThat(response.status()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(response.confirmedBy()).isEqualTo(receptionistUser.getId());
        assertThat(response.confirmedAt()).isEqualTo(NOW);
        assertThat(response.rejectReason()).isNull();

        verify(appointmentNotificationService).notifyAppointmentConfirmed(appointment);
        verify(systemAuditService).record(
                eq(receptionistUser),
                eq("APPOINTMENT_CONFIRMED"),
                eq("Appointment"),
                eq("1001"),
                eq("127.0.0.1"),
                contains("previousStatus=PENDING")
        );
    }

    @Test
    @DisplayName("FR-APT-01: Quản trị viên (ADMIN) cũng được phép xác nhận lịch PENDING")
    void adminConfirmsPendingAppointmentSuccessfully() {
        Appointment appointment = buildAppointment(1002L, AppointmentStatus.PENDING, futureSlot);

        when(appointmentRepository.findWithDetailsById(1002L)).thenReturn(Optional.of(appointment));
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        AppointmentResponse response = appointmentService.confirmAppointment(
                1002L, adminUser.getId(), Role.ADMIN, "127.0.0.1"
        );

        assertThat(response.status()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(response.confirmedBy()).isEqualTo(adminUser.getId());
        assertThat(response.confirmedAt()).isEqualTo(NOW);
        verify(appointmentNotificationService).notifyAppointmentConfirmed(appointment);
    }

    @Test
    @DisplayName("FR-APT-01 E1: Xác nhận lịch vừa bị bệnh nhân hủy (CANCELLED) -> 409 Conflict")
    void confirmCancelledAppointmentThrows409Conflict() {
        Appointment appointment = buildAppointment(1003L, AppointmentStatus.CANCELLED, futureSlot);
        when(appointmentRepository.findWithDetailsById(1003L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> appointmentService.confirmAppointment(
                1003L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("APPOINTMENT_STATUS_CONFLICT");
                    assertThat(be.getMessage()).contains("CANCELLED");
                });

        verify(appointmentRepository, never()).saveAndFlush(any());
        verify(appointmentNotificationService, never()).notifyAppointmentConfirmed(any());
    }

    @ParameterizedTest
    @EnumSource(value = AppointmentStatus.class, names = {"CONFIRMED", "REJECTED", "CHECKED_IN", "COMPLETED", "CANCELLED", "NO_SHOW"})
    @DisplayName("BR-14: Xác nhận lịch không ở trạng thái PENDING -> 409 Conflict")
    void confirmNonPendingAppointmentThrows409Conflict(AppointmentStatus currentStatus) {
        Appointment appointment = buildAppointment(1004L, currentStatus, futureSlot);
        when(appointmentRepository.findWithDetailsById(1004L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> appointmentService.confirmAppointment(
                1004L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("APPOINTMENT_STATUS_CONFLICT");
                });
    }

    @Test
    @DisplayName("Không cho xác nhận lịch nếu slot đã bị BLOCKED do bác sĩ nghỉ đột xuất -> 409 SLOT_BLOCKED")
    void confirmAppointmentWithBlockedSlotThrows409() {
        futureSlot.setStatus(TimeSlotStatus.BLOCKED);
        Appointment appointment = buildAppointment(1005L, AppointmentStatus.PENDING, futureSlot);
        when(appointmentRepository.findWithDetailsById(1005L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> appointmentService.confirmAppointment(
                1005L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SLOT_BLOCKED");
                });

        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("FR-APT-01 AC-2: Lễ tân từ chối lịch PENDING -> REJECTED, lưu lý do, giải phóng slot FULL -> AVAILABLE & gửi thông báo")
    void receptionistRejectsPendingAppointmentAndReleasesSlot() {
        Appointment appointment = buildAppointment(1006L, AppointmentStatus.PENDING, futureSlot);
        RejectAppointmentRequest request = new RejectAppointmentRequest(
                "  Chuyên khoa không phù hợp, đề nghị đặt sang Nội tổng quát  "
        );

        when(appointmentRepository.findWithDetailsById(1006L)).thenReturn(Optional.of(appointment));
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(receptionistUser.getId())).thenReturn(Optional.of(receptionistUser));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        AppointmentResponse response = appointmentService.rejectAppointment(
                1006L, request, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"
        );

        assertThat(response.status()).isEqualTo(AppointmentStatus.REJECTED);
        assertThat(response.rejectReason()).isEqualTo("Chuyên khoa không phù hợp, đề nghị đặt sang Nội tổng quát");
        assertThat(futureSlot.getBookedCount()).isEqualTo(0);
        assertThat(futureSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);

        verify(timeSlotRepository).saveAndFlush(futureSlot);
        verify(appointmentNotificationService).notifyAppointmentRejected(appointment);
        verify(systemAuditService).record(
                eq(receptionistUser),
                eq("APPOINTMENT_REJECTED"),
                eq("Appointment"),
                eq("1006"),
                eq("127.0.0.1"),
                contains("previousStatus=PENDING")
        );
    }

    @Test
    @DisplayName("FR-APT-01 A1: Từ chối lịch trên slot đang BLOCKED -> giảm bookedCount nhưng giữ nguyên BLOCKED")
    void rejectAppointmentOnBlockedSlotKeepsBlockedStatus() {
        futureSlot.setStatus(TimeSlotStatus.BLOCKED);
        futureSlot.setBookedCount(1);
        Appointment appointment = buildAppointment(1007L, AppointmentStatus.PENDING, futureSlot);
        RejectAppointmentRequest request = new RejectAppointmentRequest("Bác sĩ nghỉ đột xuất không thể khám");

        when(appointmentRepository.findWithDetailsById(1007L)).thenReturn(Optional.of(appointment));
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        AppointmentResponse response = appointmentService.rejectAppointment(
                1007L, request, adminUser.getId(), Role.ADMIN, "127.0.0.1"
        );

        assertThat(response.status()).isEqualTo(AppointmentStatus.REJECTED);
        assertThat(futureSlot.getBookedCount()).isEqualTo(0);
        assertThat(futureSlot.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
    }

    @ParameterizedTest
    @EnumSource(value = AppointmentStatus.class, names = {"CONFIRMED", "REJECTED", "CHECKED_IN", "COMPLETED", "CANCELLED", "NO_SHOW"})
    @DisplayName("BR-14: Từ chối lịch không ở trạng thái PENDING -> 409 Conflict và không đụng tới slot")
    void rejectNonPendingAppointmentThrows409Conflict(AppointmentStatus currentStatus) {
        Appointment appointment = buildAppointment(1008L, currentStatus, futureSlot);
        when(appointmentRepository.findWithDetailsById(1008L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> appointmentService.rejectAppointment(
                1008L,
                new RejectAppointmentRequest("Lý do từ chối hợp lệ"),
                receptionistUser.getId(),
                Role.RECEPTIONIST,
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("APPOINTMENT_STATUS_CONFLICT");
                });

        verify(timeSlotRepository, never()).saveAndFlush(any());
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"PATIENT", "DOCTOR"})
    @DisplayName("RBAC: Bệnh nhân và Bác sĩ không được phép xác nhận hoặc từ chối lịch khám -> 403 Forbidden")
    void patientAndDoctorCannotConfirmOrReject(Role forbiddenRole) {
        assertThatThrownBy(() -> appointmentService.confirmAppointment(1001L, 10L, forbiddenRole, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCESS_DENIED");
                });

        assertThatThrownBy(() -> appointmentService.rejectAppointment(
                1001L, new RejectAppointmentRequest("Lý do hợp lệ"), 10L, forbiddenRole, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCESS_DENIED");
                });
    }

    @Test
    @DisplayName("Không tìm thấy lịch khám -> 404 ResourceNotFoundException")
    void confirmOrRejectMissingAppointmentThrows404() {
        when(appointmentRepository.findWithDetailsById(9999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> appointmentService.confirmAppointment(
                9999L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"
        )).isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> appointmentService.rejectAppointment(
                9999L, new RejectAppointmentRequest("Lý do hợp lệ"), receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"
        )).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("T24 [FR-APT-01 biên]: Chặn xác nhận lịch quá giờ kết thúc, bác sĩ INACTIVE, lịch requiresReschedule=true, bác sĩ đang nghỉ APPROVED và lý do từ chối biên")
    void confirmAndReject_boundaryGuardsEnforced() {
        // 1. Slot đã kết thúc (NOW = 08:30, slot kết thúc 08:30) -> 400 PAST_SLOT_NOT_ALLOWED
        TimeSlot endedSlot = TimeSlot.builder()
                .id(301L).doctor(doctor).slotDate(TODAY)
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(8, 30))
                .maxPatients(1).bookedCount(1).status(TimeSlotStatus.FULL).build();
        Appointment pastApt = buildAppointment(2001L, AppointmentStatus.PENDING, endedSlot);
        when(appointmentRepository.findWithDetailsById(2001L)).thenReturn(Optional.of(pastApt));

        assertThatThrownBy(() -> appointmentService.confirmAppointment(2001L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("PAST_SLOT_NOT_ALLOWED"));

        // 2. Bác sĩ INACTIVE -> 400 DOCTOR_NOT_ACTIVE
        Appointment futureApt = buildAppointment(2002L, AppointmentStatus.PENDING, futureSlot);
        when(appointmentRepository.findWithDetailsById(2002L)).thenReturn(Optional.of(futureApt));
        doctor.setStatus(DoctorStatus.INACTIVE);

        assertThatThrownBy(() -> appointmentService.confirmAppointment(2002L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("DOCTOR_NOT_ACTIVE"));
        doctor.setStatus(DoctorStatus.ACTIVE);

        // 3. requiresReschedule=true -> 409 SLOT_BLOCKED
        futureApt.setRequiresReschedule(Boolean.TRUE);
        assertThatThrownBy(() -> appointmentService.confirmAppointment(2002L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("SLOT_BLOCKED"));
        futureApt.setRequiresReschedule(Boolean.FALSE);

        // 4. Bác sĩ có lịch nghỉ APPROVED trùng giờ -> 409 DOCTOR_ON_LEAVE
        when(doctorLeaveRepository.findOverlappingLeaves(eq(doctor.getId()), any(), any(), anyCollection()))
                .thenReturn(List.of(DoctorLeave.builder().id(55L).doctor(doctor).leaveType(LeaveType.EMERGENCY).status(LeaveStatus.APPROVED).build()));

        assertThatThrownBy(() -> appointmentService.confirmAppointment(2002L, receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("DOCTOR_ON_LEAVE");
                });

        // 5. Reject reason biên: sau trim < 5 ký tự hoặc > 500 ký tự -> 400 INVALID_REJECT_REASON
        assertThatThrownBy(() -> appointmentService.rejectAppointment(
                2002L, new RejectAppointmentRequest("  1234  "), receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_REJECT_REASON"));

        assertThatThrownBy(() -> appointmentService.rejectAppointment(
                2002L, new RejectAppointmentRequest("r".repeat(501)), receptionistUser.getId(), Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_REJECT_REASON"));
    }

    private Appointment buildAppointment(Long id, AppointmentStatus status, TimeSlot slot) {
        return Appointment.builder()
                .id(id)
                .appointmentCode("APT-20261225-00" + (id % 100))
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Đau đầu, chóng mặt nhẹ")
                .rescheduleCount(0)
                .requiresReschedule(Boolean.FALSE)
                .build();
    }
}
