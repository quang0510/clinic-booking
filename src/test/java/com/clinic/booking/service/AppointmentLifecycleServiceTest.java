package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.appointment.AppointmentResponse;
import com.clinic.booking.dto.appointment.CheckInAppointmentRequest;
import com.clinic.booking.dto.appointment.CompleteAppointmentRequest;
import com.clinic.booking.dto.appointment.MarkNoShowRequest;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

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
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task T21 (F08): Unit Tests cho Check-in (FR-APT-02, BR-15),
 * Hoàn thành buổi khám (FR-APT-03) và Đánh dấu No-show thủ công/tự động (FR-APT-03, BR-16).
 */
@ExtendWith(MockitoExtension.class)
class AppointmentLifecycleServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);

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

    private User receptionistUser;
    private User doctorUser;
    private User otherDoctorUser;
    private Patient patient;
    private Doctor doctor;
    private DoctorSchedule schedule;

    @BeforeEach
    void setUp() {
        receptionistUser = User.builder()
                .id(2L)
                .email("reception@clinic.local")
                .fullName("Lê Thị Lễ Tân")
                .role(Role.RECEPTIONIST)
                .status(UserStatus.ACTIVE)
                .build();

        doctorUser = User.builder()
                .id(3L)
                .email("doctor.a@clinic.local")
                .fullName("Nguyễn Văn Bác Sĩ")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();

        otherDoctorUser = User.builder()
                .id(4L)
                .email("doctor.b@clinic.local")
                .fullName("Trần Văn Khác")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();

        User patientUser = User.builder()
                .id(10L)
                .email("patient@clinic.local")
                .fullName("Phạm Bệnh Nhân")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        patient = Patient.builder()
                .id(100L)
                .user(patientUser)
                .patientCode("PAT-20261224-0001")
                .fullName("Phạm Bệnh Nhân")
                .phone("0901234567")
                .build();

        Specialty specialty = Specialty.builder()
                .id(1L)
                .code("CARDIO")
                .name("Tim mạch")
                .build();

        doctor = Doctor.builder()
                .id(200L)
                .user(doctorUser)
                .specialty(specialty)
                .title("BS.CKI")
                .roomNumber("P.201")
                .consultationFee(new BigDecimal("250000"))
                .status(DoctorStatus.ACTIVE)
                .build();

        schedule = DoctorSchedule.builder()
                .id(300L)
                .doctor(doctor)
                .workDate(TODAY)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(12, 0))
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(1)
                .build();
    }

    private AppointmentService serviceAt(LocalDateTime fixedNow) {
        Instant instant = fixedNow.atZone(TimeConfig.CLINIC_ZONE).toInstant();
        Clock clock = Clock.fixed(instant, TimeConfig.CLINIC_ZONE);
        return new AppointmentService(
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
                clock
        );
    }

    private Appointment buildAppointment(Long id, AppointmentStatus status, LocalDate date, LocalTime start, LocalTime end) {
        TimeSlot slot = TimeSlot.builder()
                .id(400L + id)
                .schedule(schedule)
                .doctor(doctor)
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .maxPatients(1)
                .bookedCount(1)
                .status(TimeSlotStatus.FULL)
                .version(1L)
                .build();

        return Appointment.builder()
                .id(id)
                .appointmentCode("APT-20261224-000" + id)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .rescheduleCount(0)
                .requiresReschedule(false)
                .build();
    }

    // ==================== CHECK-IN (FR-APT-02, BR-15) ====================

    @Test
    @DisplayName("TC-01 [FR-APT-02 AC-1]: Lễ tân check-in lúc 08:45 cho lịch 09:00 hôm nay -> CHECKED_IN, cấp queueNumber=1")
    void checkInAppointment_onTime_successAndAllocatesQueueNumber() {
        LocalDateTime now = LocalDateTime.of(TODAY, LocalTime.of(8, 45));
        AppointmentService service = serviceAt(now);
        Appointment appointment = buildAppointment(1L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appointment));
        when(appointmentRepository.findMaxQueueNumberByDoctorAndScheduleAndDate(200L, 300L, TODAY)).thenReturn(0);
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionistUser));

        AppointmentResponse response = service.checkInAppointment(1L, null, 2L, Role.RECEPTIONIST, "127.0.0.1");

        assertThat(response.status()).isEqualTo(AppointmentStatus.CHECKED_IN);
        assertThat(response.queueNumber()).isEqualTo(1);
        assertThat(response.checkedInAt()).isEqualTo(now);
        assertThat(response.roomNumber()).isEqualTo("P.201");
        verify(appointmentNotificationService).notifyAppointmentCheckedIn(appointment, false);
        verify(systemAuditService).record(eq(receptionistUser), eq("APPOINTMENT_CHECKED_IN"), eq("Appointment"), eq("1"), eq("127.0.0.1"), contains("queueNumber=1"));
    }

    @Test
    @DisplayName("TC-02 [FR-APT-02]: Check-in đúng biên sớm 60 phút (08:00 cho slot 09:00) -> hợp lệ và tăng queueNumber nối tiếp")
    void checkInAppointment_exact60MinutesEarly_success() {
        LocalDateTime now = LocalDateTime.of(TODAY, LocalTime.of(8, 0));
        AppointmentService service = serviceAt(now);
        Appointment appointment = buildAppointment(2L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(2L)).thenReturn(Optional.of(appointment));
        when(appointmentRepository.findMaxQueueNumberByDoctorAndScheduleAndDate(200L, 300L, TODAY)).thenReturn(4);
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionistUser));

        AppointmentResponse response = service.checkInAppointment(2L, new CheckInAppointmentRequest(false, null), 2L, Role.RECEPTIONIST, "127.0.0.1");

        assertThat(response.status()).isEqualTo(AppointmentStatus.CHECKED_IN);
        assertThat(response.queueNumber()).isEqualTo(5);
    }

    @Test
    @DisplayName("TC-03 [FR-APT-02 E2]: Check-in sớm hơn 60 phút (07:59 cho slot 09:00) -> 400 CHECK_IN_TOO_EARLY")
    void checkInAppointment_tooEarly_throwsBadRequest() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(7, 59)));
        Appointment appointment = buildAppointment(3L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(3L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.checkInAppointment(3L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("CHECK_IN_TOO_EARLY");
                });
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-04 [FR-APT-02 AC-2]: Check-in lịch ngày mai -> 400 CHECK_IN_WRONG_DATE")
    void checkInAppointment_tomorrowDate_throwsBadRequest() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(8, 45)));
        Appointment appointment = buildAppointment(4L, AppointmentStatus.CONFIRMED, TODAY.plusDays(1), LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(4L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.checkInAppointment(4L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("CHECK_IN_WRONG_DATE");
                });
    }

    @Test
    @DisplayName("TC-05 [FR-APT-02 A1]: Check-in trễ 20 phút (09:20) không bật lateOverride -> 400 CHECK_IN_LATE_CONFIRMATION_REQUIRED")
    void checkInAppointment_late16To30MinutesWithoutOverride_throwsBadRequest() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 20)));
        Appointment appointment = buildAppointment(5L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(5L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.checkInAppointment(5L, new CheckInAppointmentRequest(false, null), 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("CHECK_IN_LATE_CONFIRMATION_REQUIRED");
                });
    }

    @Test
    @DisplayName("TC-06 [FR-APT-02 A1]: Check-in trễ 20 phút (09:20) có lateOverride=true -> CHECKED_IN thành công")
    void checkInAppointment_late16To30MinutesWithOverride_success() {
        LocalDateTime now = LocalDateTime.of(TODAY, LocalTime.of(9, 20));
        AppointmentService service = serviceAt(now);
        Appointment appointment = buildAppointment(6L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(6L)).thenReturn(Optional.of(appointment));
        when(appointmentRepository.findMaxQueueNumberByDoctorAndScheduleAndDate(200L, 300L, TODAY)).thenReturn(2);
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionistUser));

        AppointmentResponse response = service.checkInAppointment(
                6L,
                new CheckInAppointmentRequest(true, "Bác sĩ đã đồng ý nhận khám trễ"),
                2L,
                Role.RECEPTIONIST,
                "127.0.0.1"
        );

        assertThat(response.status()).isEqualTo(AppointmentStatus.CHECKED_IN);
        assertThat(response.queueNumber()).isEqualTo(3);
        verify(appointmentNotificationService).notifyAppointmentCheckedIn(appointment, true);
        verify(systemAuditService).record(eq(receptionistUser), eq("APPOINTMENT_CHECKED_IN"), eq("Appointment"), eq("6"), eq("127.0.0.1"), contains("lateOverride=true"));
    }

    @Test
    @DisplayName("TC-07 [BR-15]: Check-in quá 30 phút (09:31) dù bật lateOverride=true -> 400 CHECK_IN_TOO_LATE")
    void checkInAppointment_over30MinutesLate_throwsBadRequest() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 31)));
        Appointment appointment = buildAppointment(7L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(7L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.checkInAppointment(7L, new CheckInAppointmentRequest(true, "Xin khám trễ"), 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("CHECK_IN_TOO_LATE");
                });
    }

    @Test
    @DisplayName("TC-08 [FR-APT-02 E1]: Check-in lịch đang PENDING -> 400 INVALID_STATUS_TRANSITION")
    void checkInAppointment_pendingStatus_throwsInvalidTransition() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(8, 50)));
        Appointment appointment = buildAppointment(8L, AppointmentStatus.PENDING, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(8L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.checkInAppointment(8L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_STATUS_TRANSITION");
                });
    }

    @Test
    @DisplayName("TC-09 [RBAC]: DOCTOR hoặc PATIENT gọi check-in -> 403 ACCESS_DENIED")
    void checkInAppointment_nonReceptionist_throwsForbidden() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(8, 50)));

        assertThatThrownBy(() -> service.checkInAppointment(1L, null, 3L, Role.DOCTOR, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> service.checkInAppointment(1L, null, 10L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    // ==================== COMPLETE (FR-APT-03) ====================

    @Test
    @DisplayName("TC-10 [FR-APT-03 AC-1]: Bác sĩ phụ trách hoàn thành buổi khám CHECKED_IN đã có EMR -> COMPLETED")
    void completeAppointment_withMedicalRecord_success() {
        LocalDateTime now = LocalDateTime.of(TODAY, LocalTime.of(9, 25));
        AppointmentService service = serviceAt(now);
        Appointment appointment = buildAppointment(10L, AppointmentStatus.CHECKED_IN, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.existsCompletedDiagnosisByAppointmentId(10L)).thenReturn(true);
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(3L)).thenReturn(Optional.of(doctorUser));

        AppointmentResponse response = service.completeAppointment(
                10L,
                new CompleteAppointmentRequest("Hẹn tái khám sau 2 tuần"),
                3L,
                Role.DOCTOR,
                "127.0.0.1"
        );

        assertThat(response.status()).isEqualTo(AppointmentStatus.COMPLETED);
        assertThat(response.completedAt()).isEqualTo(now);
        verify(appointmentNotificationService).notifyAppointmentCompleted(appointment);
        verify(systemAuditService).record(eq(doctorUser), eq("APPOINTMENT_COMPLETED"), eq("Appointment"), eq("10"), eq("127.0.0.1"), contains("Hẹn tái khám"));
    }

    @Test
    @DisplayName("TC-11 [FR-APT-03 E1]: Bác sĩ hoàn thành buổi khám khi chưa lưu hồ sơ bệnh án -> 400 MEDICAL_RECORD_REQUIRED")
    void completeAppointment_missingMedicalRecord_throwsBadRequest() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 25)));
        Appointment appointment = buildAppointment(11L, AppointmentStatus.CHECKED_IN, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(11L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.existsCompletedDiagnosisByAppointmentId(11L)).thenReturn(false);

        assertThatThrownBy(() -> service.completeAppointment(11L, null, 3L, Role.DOCTOR, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("MEDICAL_RECORD_REQUIRED");
                });
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-12 [IDOR]: Bác sĩ khác cố hoàn thành lịch khám không thuộc mình -> 403 ACCESS_DENIED")
    void completeAppointment_otherDoctor_throwsForbidden() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 25)));
        Appointment appointment = buildAppointment(12L, AppointmentStatus.CHECKED_IN, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(12L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.completeAppointment(12L, null, otherDoctorUser.getId(), Role.DOCTOR, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCESS_DENIED");
                });
    }

    @Test
    @DisplayName("TC-13 [BR-14]: Bác sĩ hoàn thành lịch đang CONFIRMED (chưa check-in) -> 400 INVALID_STATUS_TRANSITION")
    void completeAppointment_notCheckedIn_throwsInvalidTransition() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 25)));
        Appointment appointment = buildAppointment(13L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(13L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.completeAppointment(13L, null, 3L, Role.DOCTOR, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_STATUS_TRANSITION");
                });
    }

    @Test
    @DisplayName("TC-14 [RBAC]: RECEPTIONIST gọi complete -> 403 ACCESS_DENIED")
    void completeAppointment_nonDoctor_throwsForbidden() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 25)));

        assertThatThrownBy(() -> service.completeAppointment(1L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    // ==================== NO-SHOW (FR-APT-03, BR-16) ====================

    @Test
    @DisplayName("TC-15 [FR-APT-03 A1, BR-16]: Lễ tân đánh dấu NO_SHOW lúc 09:16 cho lịch 09:00 -> NO_SHOW")
    void markNoShow_after15Minutes_success() {
        LocalDateTime now = LocalDateTime.of(TODAY, LocalTime.of(9, 16));
        AppointmentService service = serviceAt(now);
        Appointment appointment = buildAppointment(15L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(15L)).thenReturn(Optional.of(appointment));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionistUser));

        AppointmentResponse response = service.markNoShow(
                15L,
                new MarkNoShowRequest("Gọi điện không nghe máy"),
                2L,
                Role.RECEPTIONIST,
                "127.0.0.1"
        );

        assertThat(response.status()).isEqualTo(AppointmentStatus.NO_SHOW);
        verify(appointmentNotificationService).notifyAppointmentNoShow(appointment, false);
        verify(systemAuditService).record(eq(receptionistUser), eq("APPOINTMENT_NO_SHOW"), eq("Appointment"), eq("15"), eq("127.0.0.1"), contains("mode=MANUAL"));
    }

    @Test
    @DisplayName("TC-16 [FR-APT-03 E2, BR-16]: Lễ tân đánh dấu NO_SHOW lúc 09:14 (chưa đủ 15 phút) -> 400 NO_SHOW_TOO_EARLY")
    void markNoShow_before15Minutes_throwsBadRequest() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 14)));
        Appointment appointment = buildAppointment(16L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(16L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.markNoShow(16L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("NO_SHOW_TOO_EARLY");
                });
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-17 [BR-14]: Đánh dấu NO_SHOW trên lịch đã CHECKED_IN -> 400 INVALID_STATUS_TRANSITION")
    void markNoShow_checkedInStatus_throwsInvalidTransition() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 20)));
        Appointment appointment = buildAppointment(17L, AppointmentStatus.CHECKED_IN, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findWithDetailsById(17L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> service.markNoShow(17L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_STATUS_TRANSITION");
                });
    }

    @Test
    @DisplayName("TC-18 [FR-APT-03 AC-2, BR-16]: Tác vụ tự động chạy lúc 09:35 chuyển lịch CONFIRMED 09:00 sang NO_SHOW")
    void autoMarkNoShowAppointments_overdue30Minutes_marksNoShow() {
        LocalDateTime now = LocalDateTime.of(TODAY, LocalTime.of(9, 35));
        AppointmentService service = serviceAt(now);
        Appointment overdue = buildAppointment(18L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));

        when(appointmentRepository.findOverdueAppointmentsForAutoNoShow(
                AppointmentStatus.CONFIRMED,
                TODAY,
                LocalTime.of(9, 5)
        )).thenReturn(List.of(overdue));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        int count = service.autoMarkNoShowAppointments();

        assertThat(count).isEqualTo(1);
        assertThat(overdue.getStatus()).isEqualTo(AppointmentStatus.NO_SHOW);
        verify(appointmentNotificationService).notifyAppointmentNoShow(overdue, true);
        verify(systemAuditService).record(isNull(), eq("APPOINTMENT_AUTO_NO_SHOW"), eq("Appointment"), eq("18"), eq("SYSTEM"), contains("mode=AUTO"));
    }

    @Test
    @DisplayName("TC-19 [Scheduler]: AppointmentNoShowScheduler chỉ gọi autoMarkNoShowAppointments khi enabled=true")
    void scheduler_respectsEnabledFlag() {
        AppointmentService mockService = org.mockito.Mockito.mock(AppointmentService.class);
        AppointmentNoShowScheduler scheduler = new AppointmentNoShowScheduler(mockService);

        ReflectionTestUtils.setField(scheduler, "enabled", false);
        scheduler.processOverdueNoShows();
        verify(mockService, never()).autoMarkNoShowAppointments();

        ReflectionTestUtils.setField(scheduler, "enabled", true);
        when(mockService.autoMarkNoShowAppointments()).thenReturn(2);
        scheduler.processOverdueNoShows();
        verify(mockService).autoMarkNoShowAppointments();
    }

    @Test
    @DisplayName("TC-20 [404]: Không tìm thấy lịch khám -> ResourceNotFoundException")
    void lifecycleActions_notFound_throwsResourceNotFound() {
        AppointmentService service = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 0)));
        when(appointmentRepository.findWithDetailsById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.checkInAppointment(999L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.completeAppointment(999L, null, 3L, Role.DOCTOR, "127.0.0.1"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.markNoShow(999L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("T24 [BR-15 biên giây]: Đúng +15m00s check-in thường OK; +15m01s đòi lateOverride; +30m00s với override OK; +30m01s -> 400 CHECK_IN_TOO_LATE")
    void checkIn_exact15And30MinuteSecondBoundaries() {
        Appointment apt15Exact = buildAppointment(21L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        when(appointmentRepository.findWithDetailsById(21L)).thenReturn(Optional.of(apt15Exact));
        when(appointmentRepository.findMaxQueueNumberByDoctorAndScheduleAndDate(200L, 300L, TODAY)).thenReturn(0);
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionistUser));

        // Đúng 09:15:00 -> KHÔNG cần lateOverride
        AppointmentResponse resp15 = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 15, 0)))
                .checkInAppointment(21L, new CheckInAppointmentRequest(false, null), 2L, Role.RECEPTIONIST, "127.0.0.1");
        assertThat(resp15.status()).isEqualTo(AppointmentStatus.CHECKED_IN);
        verify(appointmentNotificationService).notifyAppointmentCheckedIn(apt15Exact, false);

        // 09:15:01 không bật override -> 400 CHECK_IN_LATE_CONFIRMATION_REQUIRED
        Appointment apt15Plus1s = buildAppointment(22L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        when(appointmentRepository.findWithDetailsById(22L)).thenReturn(Optional.of(apt15Plus1s));
        assertThatThrownBy(() -> serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 15, 1)))
                .checkInAppointment(22L, new CheckInAppointmentRequest(false, null), 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("CHECK_IN_LATE_CONFIRMATION_REQUIRED"));

        // Đúng 09:30:00 có lateOverride=true -> OK
        Appointment apt30Exact = buildAppointment(23L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        when(appointmentRepository.findWithDetailsById(23L)).thenReturn(Optional.of(apt30Exact));
        AppointmentResponse resp30 = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 30, 0)))
                .checkInAppointment(23L, new CheckInAppointmentRequest(true, "Bác sĩ đồng ý"), 2L, Role.RECEPTIONIST, "127.0.0.1");
        assertThat(resp30.status()).isEqualTo(AppointmentStatus.CHECKED_IN);
        verify(appointmentNotificationService).notifyAppointmentCheckedIn(apt30Exact, true);

        // 09:30:01 dù có lateOverride=true -> 400 CHECK_IN_TOO_LATE
        Appointment apt30Plus1s = buildAppointment(24L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        when(appointmentRepository.findWithDetailsById(24L)).thenReturn(Optional.of(apt30Plus1s));
        assertThatThrownBy(() -> serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 30, 1)))
                .checkInAppointment(24L, new CheckInAppointmentRequest(true, "Quá hạn"), 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("CHECK_IN_TOO_LATE"));
    }

    @Test
    @DisplayName("T24 [BR-15 Walk-in & BLOCKED]: Lịch đặt giữa slot (createdAt > slotStart) check-in được trước slotEnd; chặn slot BLOCKED/requiresReschedule")
    void checkIn_walkInBookedMidSlotAndBlockedSlotGuards() {
        Appointment walkInMidSlot = buildAppointment(25L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        walkInMidSlot.setCreatedAt(LocalDateTime.of(TODAY, LocalTime.of(9, 20)));
        when(appointmentRepository.findWithDetailsById(25L)).thenReturn(Optional.of(walkInMidSlot));
        when(appointmentRepository.findMaxQueueNumberByDoctorAndScheduleAndDate(200L, 300L, TODAY)).thenReturn(1);
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionistUser));

        // 09:25 (trễ 25p so với slotStart, nhưng createdAt=09:20 và chưa quá slotEnd 09:30) -> check-in không cần override
        AppointmentResponse resp = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 25)))
                .checkInAppointment(25L, null, 2L, Role.RECEPTIONIST, "127.0.0.1");
        assertThat(resp.status()).isEqualTo(AppointmentStatus.CHECKED_IN);
        assertThat(resp.queueNumber()).isEqualTo(2);

        // Chặn check-in khi slot BLOCKED hoặc requiresReschedule=true
        Appointment blockedApt = buildAppointment(26L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        blockedApt.setRequiresReschedule(Boolean.TRUE);
        when(appointmentRepository.findWithDetailsById(26L)).thenReturn(Optional.of(blockedApt));

        assertThatThrownBy(() -> serviceAt(LocalDateTime.of(TODAY, LocalTime.of(8, 50)))
                .checkInAppointment(26L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SLOT_BLOCKED");
                });
    }

    @Test
    @DisplayName("T24 [BR-16 biên giây]: No-show thủ công đúng +15m00s bị chặn NO_SHOW_TOO_EARLY; +15m01s hợp lệ; chặn slot BLOCKED; auto-no-show bỏ qua requiresReschedule")
    void noShow_exact15MinuteBoundaryBlockedGuardAndAutoSkip() {
        Appointment apt = buildAppointment(27L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        when(appointmentRepository.findWithDetailsById(27L)).thenReturn(Optional.of(apt));

        // Đúng 09:15:00 -> chưa "quá 15 phút" -> 400 NO_SHOW_TOO_EARLY
        assertThatThrownBy(() -> serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 15, 0)))
                .markNoShow(27L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("NO_SHOW_TOO_EARLY"));

        // 09:15:01 -> quá 15 phút -> 200 NO_SHOW
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionistUser));
        AppointmentResponse resp = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 15, 1)))
                .markNoShow(27L, null, 2L, Role.RECEPTIONIST, "127.0.0.1");
        assertThat(resp.status()).isEqualTo(AppointmentStatus.NO_SHOW);

        // Lịch bị ảnh hưởng bác sĩ nghỉ -> chặn đánh dấu NO_SHOW thủ công (409 SLOT_BLOCKED)
        Appointment leaveApt = buildAppointment(28L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        leaveApt.getTimeSlot().setStatus(TimeSlotStatus.BLOCKED);
        when(appointmentRepository.findWithDetailsById(28L)).thenReturn(Optional.of(leaveApt));
        assertThatThrownBy(() -> serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 25)))
                .markNoShow(28L, null, 2L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SLOT_BLOCKED");
                });

        // Auto no-show tự lọc an toàn bỏ qua requiresReschedule=true và slot BLOCKED ngay cả khi repo trả về
        Appointment eligible = buildAppointment(29L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        Appointment requiresReschedule = buildAppointment(30L, AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 0), LocalTime.of(9, 30));
        requiresReschedule.setRequiresReschedule(Boolean.TRUE);
        when(appointmentRepository.findOverdueAppointmentsForAutoNoShow(AppointmentStatus.CONFIRMED, TODAY, LocalTime.of(9, 5)))
                .thenReturn(List.of(eligible, requiresReschedule, leaveApt));

        int marked = serviceAt(LocalDateTime.of(TODAY, LocalTime.of(9, 35))).autoMarkNoShowAppointments();
        assertThat(marked).isEqualTo(1);
        assertThat(eligible.getStatus()).isEqualTo(AppointmentStatus.NO_SHOW);
        assertThat(requiresReschedule.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(leaveApt.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
    }
}
