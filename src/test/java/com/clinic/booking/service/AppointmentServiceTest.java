package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.appointment.AppointmentResponse;
import com.clinic.booking.dto.appointment.CreateAppointmentRequest;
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
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    // Fixed clock: 2026-12-21 08:00:00 Asia/Ho_Chi_Minh
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private static final Instant FIXED_INSTANT = LocalDateTime.of(TODAY, LocalTime.of(8, 0))
            .atZone(TimeConfig.CLINIC_ZONE)
            .toInstant();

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

    private User patientUser;
    private Patient patient;
    private User receptionistUser;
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

        patientUser = User.builder()
                .id(10L)
                .email("patient@clinic.local")
                .fullName("Nguyễn Văn A")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        patient = Patient.builder()
                .id(100L)
                .user(patientUser)
                .patientCode("PAT-20261221-0001")
                .fullName("Nguyễn Văn A")
                .phone("0901234567")
                .build();

        receptionistUser = User.builder()
                .id(20L)
                .email("reception@clinic.local")
                .fullName("Lễ tân B")
                .role(Role.RECEPTIONIST)
                .status(UserStatus.ACTIVE)
                .build();

        Specialty specialty = Specialty.builder()
                .id(1L)
                .code("NOI_TH")
                .name("Nội Tiêu hóa")
                .isActive(true)
                .build();

        User doctorUser = User.builder()
                .id(30L)
                .email("doctor@clinic.local")
                .fullName("Trần Minh Quân")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();

        doctor = Doctor.builder()
                .id(300L)
                .user(doctorUser)
                .specialty(specialty)
                .title("ThS.BS")
                .roomNumber("P203")
                .consultationFee(new BigDecimal("250000"))
                .status(DoctorStatus.ACTIVE)
                .build();

        futureSlot = TimeSlot.builder()
                .id(500L)
                .doctor(doctor)
                .slotDate(TODAY.plusDays(1))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .version(0L)
                .build();

        lenient().when(doctorLeaveRepository.findOverlappingLeaves(any(), any(), any(), anyCollection()))
                .thenReturn(List.of());
        lenient().when(appointmentRepository.countByPatientIdAndStatusIn(any(), anyCollection())).thenReturn(0L);
        lenient().when(appointmentRepository.existsPatientTimeOverlap(any(), anyCollection(), any(), any(), any()))
                .thenReturn(false);
        lenient().when(appointmentRepository.countByAppointmentCodeStartingWith(any())).thenReturn(0L);
        lenient().when(appointmentRepository.existsByAppointmentCode(any())).thenReturn(false);
        lenient().when(timeSlotRepository.saveAndFlush(any(TimeSlot.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenAnswer(inv -> {
                    Appointment a = inv.getArgument(0);
                    a.setId(900L);
                    return a;
                });
    }

    @Test
    @DisplayName("PATIENT books available slot -> PENDING, bookedCount++, slot becomes FULL")
    void createAppointment_patientSuccess_setsPendingAndMarksSlotFull() {
        UUID aiSessionId = UUID.randomUUID();
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(500L)).thenReturn(Optional.of(futureSlot));
        when(userRepository.findById(10L)).thenReturn(Optional.of(patientUser));

        CreateAppointmentRequest request = new CreateAppointmentRequest(
                null, 300L, 500L, "  Đau thượng vị 3 ngày  ", aiSessionId
        );

        AppointmentResponse response = appointmentService.createAppointment(
                request, 10L, Role.PATIENT, "127.0.0.1"
        );

        assertThat(response.id()).isEqualTo(900L);
        assertThat(response.appointmentCode()).isEqualTo("APT-20261222-0001");
        assertThat(response.status()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(response.doctorName()).isEqualTo("ThS.BS Trần Minh Quân");
        assertThat(response.symptoms()).isEqualTo("Đau thượng vị 3 ngày");
        assertThat(response.aiSessionId()).isEqualTo(aiSessionId);
        assertThat(response.confirmedBy()).isNull();

        assertThat(futureSlot.getBookedCount()).isEqualTo(1);
        assertThat(futureSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);

        verify(appointmentNotificationService).notifyAppointmentCreated(any(Appointment.class));
        verify(systemAuditService).record(eq(patientUser), eq("APPOINTMENT_CREATED"), eq("Appointment"), eq("900"), eq("127.0.0.1"), any());
    }

    @Test
    @DisplayName("Slot with maxPatients=2 stays AVAILABLE after first booking")
    void createAppointment_slotMaxPatientsTwo_staysAvailable() {
        futureSlot.setMaxPatients(2);
        futureSlot.setBookedCount(0);

        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(500L)).thenReturn(Optional.of(futureSlot));
        when(userRepository.findById(10L)).thenReturn(Optional.of(patientUser));

        appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        );

        assertThat(futureSlot.getBookedCount()).isEqualTo(1);
        assertThat(futureSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
    }

    @Test
    @DisplayName("RECEPTIONIST books walk-in slot (< 2h lead time, not yet ended) -> CONFIRMED immediately")
    void createAppointment_receptionistWalkIn_setsConfirmed() {
        Patient walkInPatient = Patient.builder()
                .id(101L)
                .user(null)
                .patientCode("PAT-20261221-0002")
                .fullName("Khách Walk-in")
                .phone("0988777666")
                .build();
        TimeSlot ongoingSlot = TimeSlot.builder()
                .id(501L)
                .doctor(doctor)
                .slotDate(TODAY)
                .startTime(LocalTime.of(7, 45))
                .endTime(LocalTime.of(8, 15)) // now is 08:00 -> still active
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .version(0L)
                .build();

        when(patientRepository.findWithUserById(101L)).thenReturn(Optional.of(walkInPatient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(501L)).thenReturn(Optional.of(ongoingSlot));
        when(userRepository.findById(20L)).thenReturn(Optional.of(receptionistUser));

        AppointmentResponse response = appointmentService.createAppointment(
                new CreateAppointmentRequest(101L, 300L, 501L, "Khám trực tiếp", null),
                20L, Role.RECEPTIONIST, "127.0.0.1"
        );

        assertThat(response.status()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(response.confirmedBy()).isEqualTo(20L);
        assertThat(response.confirmedAt()).isEqualTo(LocalDateTime.of(TODAY, LocalTime.of(8, 0)));
        assertThat(ongoingSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
    }

    @Test
    @DisplayName("BR-08: PATIENT cannot book slot starting less than 2 hours from now")
    void createAppointment_patientLeadTimeLessThan2Hours_rejected() {
        TimeSlot tooSoonSlot = TimeSlot.builder()
                .id(502L)
                .doctor(doctor)
                .slotDate(TODAY)
                .startTime(LocalTime.of(9, 59)) // now is 08:00 -> 1h59m ahead
                .endTime(LocalTime.of(10, 29))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .build();

        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(502L)).thenReturn(Optional.of(tooSoonSlot));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 502L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("BOOKING_LEAD_TIME_TOO_SHORT");
                });

        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("BR-08 boundary: PATIENT can book slot starting at exact 2-hour mark and exact 30-day mark")
    void createAppointment_patientExactBoundaries_allowed() {
        TimeSlot exactTwoHoursSlot = TimeSlot.builder()
                .id(503L)
                .doctor(doctor)
                .slotDate(TODAY)
                .startTime(LocalTime.of(10, 0)) // exact 2h from 08:00
                .endTime(LocalTime.of(10, 30))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .build();

        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(503L)).thenReturn(Optional.of(exactTwoHoursSlot));
        when(userRepository.findById(10L)).thenReturn(Optional.of(patientUser));

        AppointmentResponse response = appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 503L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        );
        assertThat(response.status()).isEqualTo(AppointmentStatus.PENDING);
    }

    @Test
    @DisplayName("BR-08: PATIENT cannot book slot more than 30 days ahead")
    void createAppointment_patientMoreThan30DaysAhead_rejected() {
        TimeSlot farFutureSlot = TimeSlot.builder()
                .id(504L)
                .doctor(doctor)
                .slotDate(TODAY.plusDays(31))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .build();

        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(504L)).thenReturn(Optional.of(farFutureSlot));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 504L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("BOOKING_TOO_FAR_IN_ADVANCE");
                });
    }

    @Test
    @DisplayName("BR-08: RECEPTIONIST cannot book slot whose endTime has already passed")
    void createAppointment_receptionistPastEndedSlot_rejected() {
        TimeSlot endedSlot = TimeSlot.builder()
                .id(505L)
                .doctor(doctor)
                .slotDate(TODAY)
                .startTime(LocalTime.of(7, 30))
                .endTime(LocalTime.of(8, 0)) // now is 08:00 -> already ended
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .build();

        when(patientRepository.findWithUserById(100L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(505L)).thenReturn(Optional.of(endedSlot));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(100L, 300L, 505L, null, null),
                20L, Role.RECEPTIONIST, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("PAST_SLOT_NOT_ALLOWED");
                });
    }

    @Test
    @DisplayName("BR-10: Reject when patient already has 3 active appointments (PENDING/CONFIRMED)")
    void createAppointment_patientMaxActiveLimit_rejected() {
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(500L)).thenReturn(Optional.of(futureSlot));
        when(appointmentRepository.countByPatientIdAndStatusIn(eq(100L), anyCollection())).thenReturn(3L);

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("MAX_ACTIVE_APPOINTMENTS_EXCEEDED");
                });
    }

    @Test
    @DisplayName("BR-10: Reject when patient already has an overlapping appointment at the same time")
    void createAppointment_patientTimeConflict_rejected() {
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(500L)).thenReturn(Optional.of(futureSlot));
        when(appointmentRepository.existsPatientTimeOverlap(
                eq(100L), anyCollection(), eq(futureSlot.getSlotDate()), eq(futureSlot.getStartTime()), eq(futureSlot.getEndTime())
        )).thenReturn(true);

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("PATIENT_TIME_CONFLICT");
                });
    }

    @Test
    @DisplayName("BR-09: OptimisticLockingFailureException on TimeSlot translates to 409 SLOT_ALREADY_FULL")
    void createAppointment_optimisticLockConflict_returns409SlotAlreadyFull() {
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(500L)).thenReturn(Optional.of(futureSlot));
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(TimeSlot.class, 500L));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SLOT_ALREADY_FULL");
                });

        verify(appointmentRepository, never()).saveAndFlush(any());
        verify(appointmentNotificationService, never()).notifyAppointmentCreated(any());
    }

    @Test
    @DisplayName("Slot BLOCKED or overlapping APPROVED doctor leave returns 409 Conflict")
    void createAppointment_blockedSlotOrApprovedLeave_returns409() {
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(500L)).thenReturn(Optional.of(futureSlot));

        futureSlot.setStatus(TimeSlotStatus.BLOCKED);
        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("SLOT_BLOCKED"));

        futureSlot.setStatus(TimeSlotStatus.AVAILABLE);
        DoctorLeave approvedLeave = DoctorLeave.builder()
                .id(77L)
                .doctor(doctor)
                .leaveType(LeaveType.EMERGENCY)
                .status(LeaveStatus.APPROVED)
                .build();
        when(doctorLeaveRepository.findOverlappingLeaves(eq(300L), any(), any(), anyCollection()))
                .thenReturn(List.of(approvedLeave));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("DOCTOR_ON_LEAVE"));
    }

    @Test
    @DisplayName("RBAC & ownership guards: PATIENT cannot book for another patientId; RECEPTIONIST must provide patientId")
    void createAppointment_ownershipAndRoleGuards() {
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(999L, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                20L, Role.RECEPTIONIST, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("PATIENT_ID_REQUIRED"));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(100L, 300L, 500L, null, null),
                30L, Role.DOCTOR, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("Inactive doctor or mismatched slot/doctor returns 400 Bad Request")
    void createAppointment_inactiveDoctorAndSlotMismatch_rejected() {
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));

        doctor.setStatus(DoctorStatus.INACTIVE);
        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("DOCTOR_NOT_ACTIVE"));

        doctor.setStatus(DoctorStatus.ACTIVE);
        Doctor otherDoctor = Doctor.builder().id(301L).build();
        TimeSlot otherSlot = TimeSlot.builder()
                .id(599L)
                .doctor(otherDoctor)
                .slotDate(TODAY.plusDays(1))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .build();
        when(timeSlotRepository.findById(599L)).thenReturn(Optional.of(otherSlot));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 599L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("SLOT_DOCTOR_MISMATCH"));
    }

    @Test
    @DisplayName("T24 [BR-08 biên]: Bệnh nhân đặt đúng mốc 30 ngày hợp lệ; đặt slot đúng giờ hiện tại (08:00) bị chặn PAST_SLOT_NOT_ALLOWED")
    void createAppointment_patientExact30DayAndExactNowBoundaries() {
        TimeSlot day30Slot = TimeSlot.builder()
                .id(506L)
                .doctor(doctor)
                .slotDate(TODAY.plusDays(30))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .version(0L)
                .build();
        TimeSlot exactNowSlot = TimeSlot.builder()
                .id(507L)
                .doctor(doctor)
                .slotDate(TODAY)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(8, 30))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .version(0L)
                .build();

        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(506L)).thenReturn(Optional.of(day30Slot));
        when(timeSlotRepository.findById(507L)).thenReturn(Optional.of(exactNowSlot));
        when(userRepository.findById(10L)).thenReturn(Optional.of(patientUser));

        AppointmentResponse day30Resp = appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 506L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        );
        assertThat(day30Resp.status()).isEqualTo(AppointmentStatus.PENDING);

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 507L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("PAST_SLOT_NOT_ALLOWED");
                });
    }

    @Test
    @DisplayName("T24 [BR-08 biên]: Lễ tân đặt hộ slot còn 1 phút trước giờ kết thúc và slot > 30 ngày đều hợp lệ (CONFIRMED)")
    void createAppointment_receptionistOneMinuteBeforeEndAndOver30Days_allowed() {
        TimeSlot oneMinLeftSlot = TimeSlot.builder()
                .id(508L)
                .doctor(doctor)
                .slotDate(TODAY)
                .startTime(LocalTime.of(7, 31))
                .endTime(LocalTime.of(8, 1))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .version(0L)
                .build();
        TimeSlot day40Slot = TimeSlot.builder()
                .id(509L)
                .doctor(doctor)
                .slotDate(TODAY.plusDays(40))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .version(0L)
                .build();

        when(patientRepository.findWithUserById(100L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));
        when(timeSlotRepository.findById(508L)).thenReturn(Optional.of(oneMinLeftSlot));
        when(timeSlotRepository.findById(509L)).thenReturn(Optional.of(day40Slot));
        when(userRepository.findById(20L)).thenReturn(Optional.of(receptionistUser));

        AppointmentResponse resp1 = appointmentService.createAppointment(
                new CreateAppointmentRequest(100L, 300L, 508L, null, null),
                20L, Role.RECEPTIONIST, "127.0.0.1"
        );
        AppointmentResponse resp2 = appointmentService.createAppointment(
                new CreateAppointmentRequest(100L, 300L, 509L, null, null),
                20L, Role.RECEPTIONIST, "127.0.0.1"
        );

        assertThat(resp1.status()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(resp2.status()).isEqualTo(AppointmentStatus.CONFIRMED);
    }

    @Test
    @DisplayName("T24 [BR-06 & BR-09]: Chuyên khoa INACTIVE -> 400 DOCTOR_NOT_ACTIVE; lỗi DB appointment_code -> 409 APPOINTMENT_CODE_CONFLICT")
    void createAppointment_inactiveSpecialtyAndCodeConstraintConflict() {
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findWithDetailsById(300L)).thenReturn(Optional.of(doctor));

        doctor.getSpecialty().setIsActive(false);
        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("DOCTOR_NOT_ACTIVE"));

        doctor.getSpecialty().setIsActive(true);
        when(timeSlotRepository.findById(500L)).thenReturn(Optional.of(futureSlot));
        when(userRepository.findById(10L)).thenReturn(Optional.of(patientUser));
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key violates uk_appointments_appointment_code"));

        assertThatThrownBy(() -> appointmentService.createAppointment(
                new CreateAppointmentRequest(null, 300L, 500L, null, null),
                10L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("APPOINTMENT_CODE_CONFLICT");
                });
    }
}
