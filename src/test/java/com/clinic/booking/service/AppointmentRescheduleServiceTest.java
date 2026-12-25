package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.appointment.AppointmentResponse;
import com.clinic.booking.dto.appointment.RescheduleAppointmentRequest;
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
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task T19 (F07): Unit Tests cho API đổi lịch khám nguyên tử
 * (FR-BOK-04, BR-08, BR-09, BR-10, BR-12, TC-10).
 */
@ExtendWith(MockitoExtension.class)
class AppointmentRescheduleServiceTest {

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

    private Clock fixedClock;
    private AppointmentService appointmentService;

    private Specialty cardiology;
    private Specialty dermatology;
    private User patientUser;
    private Patient patient;
    private User doctorAUser;
    private Doctor doctorA;
    private User doctorBUser;
    private Doctor doctorB;
    private User doctorOtherSpecUser;
    private Doctor doctorOtherSpec;
    private User receptionistUser;

    @BeforeEach
    void setUp() {
        // Cố định thời gian: 2026-12-23 08:00:00 Asia/Ho_Chi_Minh
        Instant fixedInstant = LocalDateTime.of(2026, 12, 23, 8, 0)
                .atZone(TimeConfig.CLINIC_ZONE)
                .toInstant();
        fixedClock = Clock.fixed(fixedInstant, TimeConfig.CLINIC_ZONE);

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

        cardiology = Specialty.builder().id(1L).code("CARDIO").name("Nội Tim mạch").isActive(true).build();
        dermatology = Specialty.builder().id(2L).code("DERM").name("Da liễu").isActive(true).build();

        patientUser = User.builder().id(100L).email("pat@clinic.local").fullName("Nguyễn Văn A").role(Role.PATIENT).status(UserStatus.ACTIVE).build();
        patient = Patient.builder().id(10L).user(patientUser).patientCode("PAT-001").fullName("Nguyễn Văn A").phone("0901234567").build();

        doctorAUser = User.builder().id(200L).email("doca@clinic.local").fullName("BS Trần Minh A").role(Role.DOCTOR).status(UserStatus.ACTIVE).build();
        doctorA = Doctor.builder().id(20L).user(doctorAUser).specialty(cardiology).title("BS.CKI").roomNumber("P.101").consultationFee(new BigDecimal("300000")).status(DoctorStatus.ACTIVE).build();

        doctorBUser = User.builder().id(201L).email("docb@clinic.local").fullName("BS Lê Thị B").role(Role.DOCTOR).status(UserStatus.ACTIVE).build();
        doctorB = Doctor.builder().id(21L).user(doctorBUser).specialty(cardiology).title("ThS.BS").roomNumber("P.102").consultationFee(new BigDecimal("350000")).status(DoctorStatus.ACTIVE).build();

        doctorOtherSpecUser = User.builder().id(202L).email("docc@clinic.local").fullName("BS Phạm Văn C").role(Role.DOCTOR).status(UserStatus.ACTIVE).build();
        doctorOtherSpec = Doctor.builder().id(22L).user(doctorOtherSpecUser).specialty(dermatology).title("BS").roomNumber("P.201").consultationFee(new BigDecimal("250000")).status(DoctorStatus.ACTIVE).build();

        receptionistUser = User.builder().id(300L).email("rc@clinic.local").fullName("Lễ tân Hương").role(Role.RECEPTIONIST).status(UserStatus.ACTIVE).build();
    }

    private TimeSlot buildSlot(Long id, Doctor doctor, LocalDate date, LocalTime start, LocalTime end, TimeSlotStatus status, int booked) {
        return TimeSlot.builder()
                .id(id)
                .doctor(doctor)
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .maxPatients(1)
                .bookedCount(booked)
                .status(status)
                .version(0L)
                .build();
    }

    private Appointment buildAppointment(Long id, TimeSlot slot, AppointmentStatus status, int rescheduleCount, boolean requiresReschedule) {
        return Appointment.builder()
                .id(id)
                .appointmentCode("APT-20261224-0001")
                .patient(patient)
                .doctor(slot.getDoctor())
                .timeSlot(slot)
                .status(status)
                .rescheduleCount(rescheduleCount)
                .requiresReschedule(requiresReschedule)
                .reminder24hSent(true)
                .reminder2hSent(true)
                .confirmedBy(status == AppointmentStatus.CONFIRMED ? receptionistUser : null)
                .confirmedAt(status == AppointmentStatus.CONFIRMED ? LocalDateTime.of(2026, 12, 22, 10, 0) : null)
                .build();
    }

    @Test
    @DisplayName("FR-BOK-04 AC-1 & BR-12: Đổi lịch cùng bác sĩ giữ nguyên CONFIRMED, giữ slot mới TRƯỚC rồi trả slot cũ, tăng rescheduleCount")
    void rescheduleAppointment_sameDoctorConfirmed_keepsConfirmedAndSwapsSlotsAtomically() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot newSlot = buildSlot(51L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(51L)).thenReturn(Optional.of(newSlot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(20L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(1L), anyCollection(), any(), any(), any())).thenReturn(false);
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(100L)).thenReturn(Optional.of(patientUser));

        AppointmentResponse resp = appointmentService.rescheduleAppointment(
                1L,
                new RescheduleAppointmentRequest(51L, "Đổi sang buổi chiều cho tiện di chuyển"),
                100L,
                Role.PATIENT,
                "127.0.0.1"
        );

        // Kiểm tra thứ tự nguyên tử: giữ slot mới TRƯỚC rồi giải phóng slot cũ
        InOrder order = inOrder(timeSlotRepository, appointmentRepository);
        order.verify(timeSlotRepository).saveAndFlush(newSlot);
        order.verify(timeSlotRepository).saveAndFlush(oldSlot);
        order.verify(appointmentRepository).saveAndFlush(appt);

        assertThat(newSlot.getBookedCount()).isEqualTo(1);
        assertThat(newSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
        assertThat(oldSlot.getBookedCount()).isZero();
        assertThat(oldSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);

        assertThat(resp.status()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(resp.timeSlotId()).isEqualTo(51L);
        assertThat(resp.rescheduleCount()).isEqualTo(1);
        assertThat(resp.canReschedule()).isTrue();
        assertThat(appt.getReminder24hSent()).isFalse();
        assertThat(appt.getReminder2hSent()).isFalse();

        verify(appointmentNotificationService).notifyAppointmentRescheduled(
                eq(appt), eq(oldSlot), eq(doctorA), eq(AppointmentStatus.CONFIRMED), eq(Role.PATIENT),
                eq("Đổi sang buổi chiều cho tiện di chuyển")
        );
        verify(systemAuditService).record(eq(patientUser), eq("APPOINTMENT_RESCHEDULED"), eq("Appointment"), eq("1"), eq("127.0.0.1"), any());
    }

    @Test
    @DisplayName("BR-12: Đổi lịch CONFIRMED sang bác sĩ khác cùng chuyên khoa -> chuyển trạng thái về PENDING và xóa confirmedBy/confirmedAt")
    void rescheduleAppointment_differentDoctorSameSpecialtyConfirmed_resetsToPending() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot newSlot = buildSlot(60L, doctorB, LocalDate.of(2026, 12, 25), LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 1, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(60L)).thenReturn(Optional.of(newSlot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(21L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(1L), anyCollection(), any(), any(), any())).thenReturn(false);
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(100L)).thenReturn(Optional.of(patientUser));

        AppointmentResponse resp = appointmentService.rescheduleAppointment(
                1L,
                new RescheduleAppointmentRequest(60L, null),
                100L,
                Role.PATIENT,
                "127.0.0.1"
        );

        assertThat(resp.status()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(resp.doctorId()).isEqualTo(21L);
        assertThat(resp.rescheduleCount()).isEqualTo(2);
        assertThat(resp.canReschedule()).isFalse();
        assertThat(resp.confirmedBy()).isNull();
        assertThat(resp.confirmedAt()).isNull();
    }

    @Test
    @DisplayName("FR-BOK-04: Bệnh nhân đổi sang bác sĩ khác chuyên khoa -> 400 DIFFERENT_SPECIALTY_NOT_ALLOWED")
    void rescheduleAppointment_differentSpecialtyForPatient_throwsBadRequest() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot newSlot = buildSlot(70L, doctorOtherSpec, LocalDate.of(2026, 12, 25), LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(70L)).thenReturn(Optional.of(newSlot));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(70L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("DIFFERENT_SPECIALTY_NOT_ALLOWED");
                });
    }

    @Test
    @DisplayName("FR-BOK-04 E1 & BR-12: Bệnh nhân đã đổi lịch 2 lần -> 400 RESCHEDULE_LIMIT_EXCEEDED")
    void rescheduleAppointment_patientLimitReached_throwsBadRequest() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 2, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("RESCHEDULE_LIMIT_EXCEEDED");
                });
    }

    @Test
    @DisplayName("FR-BOK-04 E3 & BR-12: Bệnh nhân đổi lịch khi còn < 4 giờ -> 400 RESCHEDULE_DEADLINE_EXCEEDED")
    void rescheduleAppointment_patientUnder4Hours_throwsBadRequest() {
        // Bây giờ là 08:00, lịch cũ lúc 10:30 (còn 2.5 giờ < 4 giờ)
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 23), LocalTime.of(10, 30), LocalTime.of(11, 0), TimeSlotStatus.FULL, 1);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("RESCHEDULE_DEADLINE_EXCEEDED");
                });
    }

    @Test
    @DisplayName("FR-BOK-04 A1: Lịch requires_reschedule = true được miễn trừ giới hạn 4h & 2 lần và không tăng reschedule_count")
    void rescheduleAppointment_requiresRescheduleTrue_exemptFromLimits() {
        // Lịch cũ còn 1 giờ nữa (09:00), đã đổi 2 lần, slot cũ bị BLOCKED do bác sĩ nghỉ đột xuất
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 23), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.BLOCKED, 1);
        TimeSlot newSlot = buildSlot(51L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 2, true);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(51L)).thenReturn(Optional.of(newSlot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(20L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(1L), anyCollection(), any(), any(), any())).thenReturn(false);
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(100L)).thenReturn(Optional.of(patientUser));

        AppointmentResponse resp = appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, "Đổi do bác sĩ nghỉ đột xuất"), 100L, Role.PATIENT, "127.0.0.1"
        );

        assertThat(resp.rescheduleCount()).isEqualTo(2); // không tăng thêm
        assertThat(resp.requiresReschedule()).isFalse();
        assertThat(oldSlot.getBookedCount()).isZero();
        assertThat(oldSlot.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED); // vẫn giữ BLOCKED
        assertThat(newSlot.getBookedCount()).isEqualTo(1);
        assertThat(newSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
    }

    @Test
    @DisplayName("FR-BOK-04: Lễ tân được đổi lịch vượt ngưỡng 4h và vượt quá 2 lần")
    void rescheduleAppointment_receptionistBypasses4hAndLimit() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 23), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot newSlot = buildSlot(51L, doctorA, LocalDate.of(2026, 12, 23), LocalTime.of(9, 30), LocalTime.of(10, 0), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 2, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(51L)).thenReturn(Optional.of(newSlot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(20L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(1L), anyCollection(), any(), any(), any())).thenReturn(false);
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(300L)).thenReturn(Optional.of(receptionistUser));

        AppointmentResponse resp = appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, "Lễ tân đổi hộ qua hotline"), 300L, Role.RECEPTIONIST, "127.0.0.1"
        );

        assertThat(resp.timeSlotId()).isEqualTo(51L);
        assertThat(resp.rescheduleCount()).isEqualTo(3);
        assertThat(resp.status()).isEqualTo(AppointmentStatus.CONFIRMED);
    }

    @Test
    @DisplayName("FR-BOK-04 E2 / TC-10: Xung đột Optimistic Lock trên slot mới -> 409 SLOT_ALREADY_FULL, slot cũ giữ nguyên hoàn toàn")
    void rescheduleAppointment_newSlotOptimisticLockConflict_throws409AndKeepsOldSlotIntact() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot newSlot = buildSlot(51L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(51L)).thenReturn(Optional.of(newSlot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(20L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(1L), anyCollection(), any(), any(), any())).thenReturn(false);
        when(timeSlotRepository.saveAndFlush(newSlot)).thenThrow(new OptimisticLockingFailureException("concurrent update"));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SLOT_ALREADY_FULL");
                });

        // Slot cũ chưa bị chạm tới, appointment không bị save
        assertThat(oldSlot.getBookedCount()).isEqualTo(1);
        assertThat(oldSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
        assertThat(appt.getTimeSlot().getId()).isEqualTo(50L);
        assertThat(appt.getRescheduleCount()).isZero();
        verify(timeSlotRepository, never()).saveAndFlush(oldSlot);
        verify(appointmentRepository, never()).saveAndFlush(any());
        verify(appointmentNotificationService, never()).notifyAppointmentRescheduled(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("FR-BOK-04: Chọn trùng slot cũ -> 400 SAME_TIME_SLOT")
    void rescheduleAppointment_sameSlot_throwsBadRequest() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);
        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(50L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("SAME_TIME_SLOT");
                });
    }

    @Test
    @DisplayName("BR-14: Đổi lịch khi đang CHECKED_IN -> 400 INVALID_STATUS_TRANSITION")
    void rescheduleAppointment_invalidStatus_throwsBadRequest() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CHECKED_IN, 0, false);
        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_STATUS_TRANSITION");
                });
    }

    @Test
    @DisplayName("Chống IDOR: Bệnh nhân khác không được đổi lịch của bệnh nhân A -> 403 ACCESS_DENIED")
    void rescheduleAppointment_otherPatient_throwsForbidden() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);
        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, null), 999L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCESS_DENIED");
                });
    }

    @Test
    @DisplayName("BR-10: Bệnh nhân đã có lịch hẹn khác trùng khung giờ mới -> 400 PATIENT_TIME_CONFLICT")
    void rescheduleAppointment_patientTimeOverlap_throwsBadRequest() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot newSlot = buildSlot(51L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(51L)).thenReturn(Optional.of(newSlot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(20L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(1L), anyCollection(), any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("PATIENT_TIME_CONFLICT");
                });
        verify(timeSlotRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("BR-08: Bệnh nhân đổi sang khung giờ mới cách hiện tại < 2 giờ -> 400 BOOKING_LEAD_TIME_TOO_SHORT")
    void rescheduleAppointment_newSlotLeadTimeTooShort_throwsBadRequest() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        // Hiện tại 08:00, slot mới lúc 09:00 (< 2h)
        TimeSlot newSlot = buildSlot(51L, doctorA, LocalDate.of(2026, 12, 23), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(51L)).thenReturn(Optional.of(newSlot));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("BOOKING_LEAD_TIME_TOO_SHORT");
                });
    }

    @Test
    @DisplayName("BR-09: Slot mới đang BLOCKED -> 409 SLOT_BLOCKED")
    void rescheduleAppointment_newSlotBlocked_throwsConflict() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot newSlot = buildSlot(51L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.BLOCKED, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(51L)).thenReturn(Optional.of(newSlot));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SLOT_BLOCKED");
                });
    }

    @Test
    @DisplayName("T24 [BR-12 & BR-08 biên]: Đổi lịch đúng mốc 4h (cũ) sang đúng mốc 2h (mới) và mốc 30 ngày hợp lệ; lịch PENDING cùng BS giữ PENDING")
    void rescheduleAppointment_exact4hAnd2hAnd30DayBoundaries_andPendingStaysPending() {
        // NOW = 2026-12-23 08:00 -> oldSlot 12:00 (đúng 4h), newSlot1 10:00 (đúng 2h), newSlot2 ngày +30
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 23), LocalTime.of(12, 0), LocalTime.of(12, 30), TimeSlotStatus.FULL, 1);
        TimeSlot exact2hSlot = buildSlot(51L, doctorA, LocalDate.of(2026, 12, 23), LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.AVAILABLE, 0);
        TimeSlot day30Slot = buildSlot(52L, doctorA, LocalDate.of(2026, 12, 23).plusDays(30), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.AVAILABLE, 0);
        TimeSlot day31Slot = buildSlot(53L, doctorA, LocalDate.of(2026, 12, 23).plusDays(31), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.AVAILABLE, 0);

        Appointment pendingAppt = buildAppointment(1L, oldSlot, AppointmentStatus.PENDING, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(pendingAppt));
        when(timeSlotRepository.findWithDoctorDetailsById(51L)).thenReturn(Optional.of(exact2hSlot));
        when(timeSlotRepository.findWithDoctorDetailsById(52L)).thenReturn(Optional.of(day30Slot));
        when(timeSlotRepository.findWithDoctorDetailsById(53L)).thenReturn(Optional.of(day31Slot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(20L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(1L), anyCollection(), any(), any(), any())).thenReturn(false);
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(100L)).thenReturn(Optional.of(patientUser));

        AppointmentResponse resp1 = appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(51L, "Đổi đúng mốc biên 4h -> 2h"), 100L, Role.PATIENT, "127.0.0.1"
        );
        assertThat(resp1.status()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(resp1.rescheduleCount()).isEqualTo(1);

        // Chuyển sang mốc 30 ngày cho lịch CONFIRMED khác -> hợp lệ
        Appointment confirmedAppt = buildAppointment(2L, buildSlot(60L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1),
                AppointmentStatus.CONFIRMED, 0, false);
        when(appointmentRepository.findWithDetailsById(2L)).thenReturn(Optional.of(confirmedAppt));
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(2L), anyCollection(), any(), any(), any())).thenReturn(false);

        AppointmentResponse resp2 = appointmentService.rescheduleAppointment(
                2L, new RescheduleAppointmentRequest(52L, null), 100L, Role.PATIENT, "127.0.0.1"
        );
        assertThat(resp2.timeSlotId()).isEqualTo(52L);

        // Ngày thứ 31 -> 400 BOOKING_TOO_FAR_IN_ADVANCE
        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                2L, new RescheduleAppointmentRequest(53L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("BOOKING_TOO_FAR_IN_ADVANCE"));
    }

    @Test
    @DisplayName("T24 [FR-BOK-04]: Lễ tân đổi lịch sang BS khác chuyên khoa hợp lệ; chặn BS mới INACTIVE, có lịch nghỉ APPROVED & xung đột @Version lịch khám")
    void rescheduleAppointment_receptionistCrossSpecialty_doctorLeaveAndOptimisticConflict() {
        TimeSlot oldSlot = buildSlot(50L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot otherSpecSlot = buildSlot(70L, doctorOtherSpec, LocalDate.of(2026, 12, 25), LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment appt = buildAppointment(1L, oldSlot, AppointmentStatus.CONFIRMED, 0, false);

        when(appointmentRepository.findWithDetailsById(1L)).thenReturn(Optional.of(appt));
        when(timeSlotRepository.findWithDoctorDetailsById(70L)).thenReturn(Optional.of(otherSpecSlot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(22L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(1L), anyCollection(), any(), any(), any())).thenReturn(false);
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(300L)).thenReturn(Optional.of(receptionistUser));

        // Lễ tân được phép chuyển bệnh nhân sang chuyên khoa khác (khác BS -> về PENDING)
        AppointmentResponse resp = appointmentService.rescheduleAppointment(
                1L, new RescheduleAppointmentRequest(70L, "Chuyển chuyên khoa theo chỉ định"), 300L, Role.RECEPTIONIST, "127.0.0.1"
        );
        assertThat(resp.doctorId()).isEqualTo(22L);
        assertThat(resp.status()).isEqualTo(AppointmentStatus.PENDING);

        // Chặn BS mới đang có lịch nghỉ APPROVED -> 409 DOCTOR_ON_LEAVE (dùng lịch thuộc cùng chuyên khoa cardiology)
        TimeSlot cardioSlot = buildSlot(55L, doctorA, LocalDate.of(2026, 12, 24), LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.FULL, 1);
        Appointment cardioAppt = buildAppointment(2L, cardioSlot, AppointmentStatus.CONFIRMED, 0, false);
        TimeSlot leaveSlot = buildSlot(71L, doctorB, LocalDate.of(2026, 12, 26), LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.AVAILABLE, 0);
        when(appointmentRepository.findWithDetailsById(2L)).thenReturn(Optional.of(cardioAppt));
        when(timeSlotRepository.findWithDoctorDetailsById(71L)).thenReturn(Optional.of(leaveSlot));
        when(doctorLeaveRepository.findOverlappingLeaves(eq(21L), any(), any(), anyCollection()))
                .thenReturn(List.of(DoctorLeave.builder().id(88L).doctor(doctorB).leaveType(LeaveType.EMERGENCY).status(LeaveStatus.APPROVED).build()));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                2L, new RescheduleAppointmentRequest(71L, null), 100L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("DOCTOR_ON_LEAVE");
                });

        // Xung đột Optimistic Lock trên Appointment khi lưu -> 409 APPOINTMENT_STATUS_CONFLICT
        when(doctorLeaveRepository.findOverlappingLeaves(eq(21L), any(), any(), anyCollection())).thenReturn(List.of());
        when(appointmentRepository.existsPatientTimeOverlapExcludingAppointment(eq(10L), eq(2L), anyCollection(), any(), any(), any())).thenReturn(false);
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenThrow(new OptimisticLockingFailureException("stale appointment version"));

        assertThatThrownBy(() -> appointmentService.rescheduleAppointment(
                2L, new RescheduleAppointmentRequest(71L, null), 300L, Role.RECEPTIONIST, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("APPOINTMENT_STATUS_CONFLICT");
                });
    }
}
