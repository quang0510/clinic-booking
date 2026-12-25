package com.clinic.booking.service;

import com.clinic.booking.dto.doctor.TimeSlotResponse;
import com.clinic.booking.dto.schedule.CreateDoctorScheduleRequest;
import com.clinic.booking.dto.schedule.CreateDoctorScheduleResponse;
import com.clinic.booking.dto.schedule.ScheduleCreationMode;
import com.clinic.booking.dto.schedule.UpdateTimeSlotStatusRequest;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.TimeSlotStatus;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.DoctorScheduleRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorScheduleServiceTest {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    // 2026-12-20 10:00:00 +07:00 (Sunday)
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-12-20T03:00:00Z"),
            CLINIC_ZONE
    );

    @Mock
    private DoctorScheduleRepository doctorScheduleRepository;

    @Mock
    private TimeSlotRepository timeSlotRepository;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SystemAuditService systemAuditService;

    private DoctorScheduleService service;

    @BeforeEach
    void setUp() {
        service = new DoctorScheduleService(
                doctorScheduleRepository,
                timeSlotRepository,
                doctorRepository,
                userRepository,
                systemAuditService,
                FIXED_CLOCK
        );
    }

    @Test
    void createSchedules_singleDay_generates8ConsecutiveSlotsAndRecordsAudit() {
        Doctor doctor = sampleDoctor(10L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, true);
        User admin = sampleUser(1L, "Quản trị viên", Role.ADMIN, UserStatus.ACTIVE);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));
        when(doctorScheduleRepository.findOverlappingSchedules(10L, tomorrow, LocalTime.of(8, 0), LocalTime.of(12, 0)))
                .thenReturn(List.of());
        when(doctorScheduleRepository.countOverlappingApprovedLeaves(eq(10L), any(), any())).thenReturn(0L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(doctorScheduleRepository.saveAndFlush(any(DoctorSchedule.class))).thenAnswer(inv -> {
            DoctorSchedule sch = inv.getArgument(0);
            sch.setId(100L);
            return sch;
        });
        AtomicLong slotSeq = new AtomicLong(1000L);
        when(timeSlotRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> {
            List<TimeSlot> slots = inv.getArgument(0);
            slots.forEach(s -> s.setId(slotSeq.incrementAndGet()));
            return slots;
        });

        CreateDoctorScheduleRequest request = new CreateDoctorScheduleRequest(
                10L,
                ScheduleCreationMode.SINGLE,
                tomorrow,
                null,
                null,
                LocalTime.of(8, 0),
                LocalTime.of(12, 0),
                30,
                1
        );

        CreateDoctorScheduleResponse result = service.createSchedules(request, 1L, "127.0.0.1");

        assertThat(result.schedules()).hasSize(1);
        assertThat(result.totalGeneratedSlots()).isEqualTo(8);
        assertThat(result.schedules().get(0).generatedSlotCount()).isEqualTo(8);
        assertThat(result.schedules().get(0).availableSlotCount()).isEqualTo(8);
        assertThat(result.schedules().get(0).slots()).hasSize(8);
        assertThat(result.schedules().get(0).slots().get(0).startTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(result.schedules().get(0).slots().get(0).endTime()).isEqualTo(LocalTime.of(8, 30));
        assertThat(result.schedules().get(0).slots().get(7).startTime()).isEqualTo(LocalTime.of(11, 30));
        assertThat(result.schedules().get(0).slots().get(7).endTime()).isEqualTo(LocalTime.of(12, 0));

        verify(systemAuditService).record(
                eq(admin),
                eq("CREATE_DOCTOR_SCHEDULE"),
                eq("DOCTOR_SCHEDULE"),
                eq("100"),
                eq("127.0.0.1"),
                any()
        );
    }

    @Test
    void createSchedules_rangeModeByDaysOfWeek_generatesSchedulesForMatchingDates() {
        Doctor doctor = sampleDoctor(10L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, true);
        User admin = sampleUser(1L, "Quản trị viên", Role.ADMIN, UserStatus.ACTIVE);
        // 2026-12-21 (Mon=1) .. 2026-12-27 (Sun=0) -> Mon(21), Wed(23), Fri(25)
        LocalDate fromDate = LocalDate.of(2026, 12, 21);
        LocalDate toDate = LocalDate.of(2026, 12, 27);

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));
        when(doctorScheduleRepository.findOverlappingSchedules(eq(10L), any(), any(), any())).thenReturn(List.of());
        when(doctorScheduleRepository.countOverlappingApprovedLeaves(eq(10L), any(), any())).thenReturn(0L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        AtomicLong scheduleSeq = new AtomicLong(200L);
        when(doctorScheduleRepository.saveAndFlush(any(DoctorSchedule.class))).thenAnswer(inv -> {
            DoctorSchedule sch = inv.getArgument(0);
            sch.setId(scheduleSeq.incrementAndGet());
            return sch;
        });
        AtomicLong slotSeq = new AtomicLong(2000L);
        when(timeSlotRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> {
            List<TimeSlot> slots = inv.getArgument(0);
            slots.forEach(s -> s.setId(slotSeq.incrementAndGet()));
            return slots;
        });

        CreateDoctorScheduleRequest request = new CreateDoctorScheduleRequest(
                10L,
                ScheduleCreationMode.RANGE,
                fromDate,
                toDate,
                List.of(1, 3, 5),
                LocalTime.of(13, 30),
                LocalTime.of(15, 30),
                30,
                2
        );

        CreateDoctorScheduleResponse result = service.createSchedules(request, 1L, "127.0.0.1");

        assertThat(result.schedules()).hasSize(3);
        assertThat(result.schedules())
                .extracting(s -> s.workDate())
                .containsExactly(
                        LocalDate.of(2026, 12, 21),
                        LocalDate.of(2026, 12, 23),
                        LocalDate.of(2026, 12, 25)
                );
        assertThat(result.totalGeneratedSlots()).isEqualTo(12);
    }

    @Test
    void createSchedules_rejectsOverlappingShift_with409Conflict() {
        Doctor doctor = sampleDoctor(10L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, true);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);
        DoctorSchedule existing = DoctorSchedule.builder()
                .id(50L)
                .doctor(doctor)
                .workDate(tomorrow)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(12, 0))
                .build();

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));
        when(doctorScheduleRepository.findOverlappingSchedules(10L, tomorrow, LocalTime.of(11, 0), LocalTime.of(14, 0)))
                .thenReturn(List.of(existing));

        CreateDoctorScheduleRequest request = new CreateDoctorScheduleRequest(
                10L,
                ScheduleCreationMode.SINGLE,
                tomorrow,
                null,
                null,
                LocalTime.of(11, 0),
                LocalTime.of(14, 0),
                30,
                1
        );

        assertThatThrownBy(() -> service.createSchedules(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SCHEDULE_OVERLAP");
                });

        verify(doctorScheduleRepository, never()).save(any());
        verify(timeSlotRepository, never()).saveAll(anyList());
    }

    @Test
    void createSchedules_rejectsOverlappingApprovedLeave_with409Conflict() {
        Doctor doctor = sampleDoctor(10L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, true);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));
        when(doctorScheduleRepository.findOverlappingSchedules(10L, tomorrow, LocalTime.of(8, 0), LocalTime.of(12, 0)))
                .thenReturn(List.of());
        when(doctorScheduleRepository.countOverlappingApprovedLeaves(eq(10L), any(), any())).thenReturn(1L);

        CreateDoctorScheduleRequest request = new CreateDoctorScheduleRequest(
                10L,
                ScheduleCreationMode.SINGLE,
                tomorrow,
                null,
                null,
                LocalTime.of(8, 0),
                LocalTime.of(12, 0),
                30,
                1
        );

        assertThatThrownBy(() -> service.createSchedules(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("OVERLAPS_APPROVED_LEAVE");
                });

        verify(doctorScheduleRepository, never()).save(any());
    }

    @Test
    void createSchedules_rejectsInvalidBoundaries() {
        Doctor inactiveDoctor = sampleDoctor(11L, DoctorStatus.INACTIVE, UserStatus.ACTIVE, true);
        when(doctorRepository.findWithDetailsById(11L)).thenReturn(Optional.of(inactiveDoctor));

        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(11L, ScheduleCreationMode.SINGLE, LocalDate.of(2026, 12, 21),
                        null, null, LocalTime.of(8, 0), LocalTime.of(12, 0), 30, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("DOCTOR_INACTIVE");

        Doctor activeDoctor = sampleDoctor(10L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, true);
        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(activeDoctor));

        // Past date (FR-SCH-01 E3)
        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.SINGLE, LocalDate.of(2026, 12, 19),
                        null, null, LocalTime.of(8, 0), LocalTime.of(12, 0), 30, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("PAST_DATE_NOT_ALLOWED");

        // endTime <= startTime (FR-SCH-01 E2)
        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.SINGLE, LocalDate.of(2026, 12, 21),
                        null, null, LocalTime.of(12, 0), LocalTime.of(12, 0), 30, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("INVALID_TIME_RANGE");

        // Shift shorter than slot duration (FR-SCH-01 E2)
        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.SINGLE, LocalDate.of(2026, 12, 21),
                        null, null, LocalTime.of(8, 0), LocalTime.of(8, 20), 30, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("SHIFT_SHORTER_THAN_SLOT");

        // Unsupported slot duration
        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.SINGLE, LocalDate.of(2026, 12, 21),
                        null, null, LocalTime.of(8, 0), LocalTime.of(12, 0), 25, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("INVALID_SLOT_DURATION");

        // Range mode with no matching day of week (2026-12-21 is Mon, asking for Sun=0)
        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.RANGE, LocalDate.of(2026, 12, 21),
                        LocalDate.of(2026, 12, 22), List.of(0), LocalTime.of(8, 0), LocalTime.of(12, 0), 30, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("NO_MATCHING_WORK_DAYS");
    }

    @Test
    void updateSlotStatus_blocksEmptySlot_andRejectsBookedOrInvalidOrLeaveOverlap() {
        Doctor doctor = sampleDoctor(10L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, true);
        User admin = sampleUser(1L, "Quản trị viên", Role.ADMIN, UserStatus.ACTIVE);
        DoctorSchedule schedule = DoctorSchedule.builder()
                .id(100L)
                .doctor(doctor)
                .workDate(LocalDate.of(2026, 12, 21))
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(12, 0))
                .build();

        TimeSlot emptySlot = TimeSlot.builder()
                .id(501L)
                .schedule(schedule)
                .doctor(doctor)
                .slotDate(LocalDate.of(2026, 12, 21))
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(8, 30))
                .maxPatients(1)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .build();

        when(doctorScheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(timeSlotRepository.findByIdAndScheduleId(501L, 100L)).thenReturn(Optional.of(emptySlot));
        when(timeSlotRepository.saveAndFlush(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        TimeSlotResponse blocked = service.updateSlotStatus(
                100L, 501L, new UpdateTimeSlotStatusRequest(TimeSlotStatus.BLOCKED), 1L, "127.0.0.1"
        );
        assertThat(blocked.status()).isEqualTo(TimeSlotStatus.BLOCKED);
        ArgumentCaptor<TimeSlot> savedCaptor = ArgumentCaptor.forClass(TimeSlot.class);
        verify(timeSlotRepository).saveAndFlush(savedCaptor.capture());
        assertThat(savedCaptor.getValue().getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);

        // Reject FULL manual status
        assertThatThrownBy(() -> service.updateSlotStatus(
                100L, 501L, new UpdateTimeSlotStatusRequest(TimeSlotStatus.FULL), 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("INVALID_SLOT_STATUS");

        // Reject unblocking when overlapping approved leave
        when(doctorScheduleRepository.countOverlappingApprovedLeaves(eq(10L), any(), any())).thenReturn(1L);
        assertThatThrownBy(() -> service.updateSlotStatus(
                100L, 501L, new UpdateTimeSlotStatusRequest(TimeSlotStatus.AVAILABLE), 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("OVERLAPS_APPROVED_LEAVE");

        // Reject blocking a booked slot
        TimeSlot bookedSlot = TimeSlot.builder()
                .id(502L)
                .schedule(schedule)
                .doctor(doctor)
                .slotDate(LocalDate.of(2026, 12, 21))
                .startTime(LocalTime.of(8, 30))
                .endTime(LocalTime.of(9, 0))
                .maxPatients(1)
                .bookedCount(1)
                .status(TimeSlotStatus.FULL)
                .build();
        when(timeSlotRepository.findByIdAndScheduleId(502L, 100L)).thenReturn(Optional.of(bookedSlot));

        assertThatThrownBy(() -> service.updateSlotStatus(
                100L, 502L, new UpdateTimeSlotStatusRequest(TimeSlotStatus.BLOCKED), 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("SLOT_HAS_BOOKINGS");
    }

    @Test
    void createSchedules_exactSingleSlotAndNonDivisibleRemainderBoundaries() {
        Doctor doctor = sampleDoctor(10L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, true);
        User admin = sampleUser(1L, "Quản trị viên", Role.ADMIN, UserStatus.ACTIVE);
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);

        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(doctor));
        when(doctorScheduleRepository.findOverlappingSchedules(eq(10L), any(), any(), any())).thenReturn(List.of());
        when(doctorScheduleRepository.countOverlappingApprovedLeaves(eq(10L), any(), any())).thenReturn(0L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        AtomicLong scheduleSeq = new AtomicLong(300L);
        when(doctorScheduleRepository.saveAndFlush(any(DoctorSchedule.class))).thenAnswer(inv -> {
            DoctorSchedule sch = inv.getArgument(0);
            sch.setId(scheduleSeq.incrementAndGet());
            return sch;
        });
        AtomicLong slotSeq = new AtomicLong(3000L);
        when(timeSlotRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> {
            List<TimeSlot> slots = inv.getArgument(0);
            slots.forEach(s -> s.setId(slotSeq.incrementAndGet()));
            return slots;
        });

        // Exact boundary: 30-min shift with 30-min slot -> exactly 1 slot
        CreateDoctorScheduleResponse singleSlotRes = service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.SINGLE, tomorrow, null, null,
                        LocalTime.of(8, 0), LocalTime.of(8, 30), 30, 1),
                1L, "127.0.0.1"
        );
        assertThat(singleSlotRes.totalGeneratedSlots()).isEqualTo(1);
        assertThat(singleSlotRes.schedules().get(0).slots().get(0).startTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(singleSlotRes.schedules().get(0).slots().get(0).endTime()).isEqualTo(LocalTime.of(8, 30));

        // Non-divisible shift: 100-min shift (08:00..09:40) with 30-min slot -> 3 full slots, drops 10-min remainder
        CreateDoctorScheduleResponse remainderRes = service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.SINGLE, tomorrow.plusDays(1), null, null,
                        LocalTime.of(8, 0), LocalTime.of(9, 40), 30, 2),
                1L, "127.0.0.1"
        );
        assertThat(remainderRes.totalGeneratedSlots()).isEqualTo(3);
        assertThat(remainderRes.schedules().get(0).slots().get(2).endTime()).isEqualTo(LocalTime.of(9, 30));
    }

    @Test
    void createAndUpdateSchedules_additionalBoundaries_pastTodayTimeRangeLimitInactiveSpecialtyAndPastSlot() {
        // getSchedules invalid range -> 400 INVALID_DATE_RANGE
        assertThatThrownBy(() -> service.getSchedules(null, null, LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 21)))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("INVALID_DATE_RANGE");

        // Doctor in INACTIVE specialty -> 400 DOCTOR_INACTIVE (BR-06)
        Doctor inactiveSpecDoctor = sampleDoctor(12L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, false);
        when(doctorRepository.findWithDetailsById(12L)).thenReturn(Optional.of(inactiveSpecDoctor));
        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(12L, ScheduleCreationMode.SINGLE, LocalDate.of(2026, 12, 21),
                        null, null, LocalTime.of(8, 0), LocalTime.of(12, 0), 30, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("DOCTOR_INACTIVE");

        Doctor activeDoctor = sampleDoctor(10L, DoctorStatus.ACTIVE, UserStatus.ACTIVE, true);
        when(doctorRepository.findWithDetailsById(10L)).thenReturn(Optional.of(activeDoctor));

        // Today's shift already ended (FIXED_CLOCK = 2026-12-20 10:00) -> 400 PAST_TIME_NOT_ALLOWED
        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.SINGLE, LocalDate.of(2026, 12, 20),
                        null, null, LocalTime.of(8, 0), LocalTime.of(10, 0), 30, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("PAST_TIME_NOT_ALLOWED");

        // Range > 90 days -> 400 DATE_RANGE_TOO_LONG
        assertThatThrownBy(() -> service.createSchedules(
                new CreateDoctorScheduleRequest(10L, ScheduleCreationMode.RANGE, LocalDate.of(2026, 12, 21),
                        LocalDate.of(2026, 12, 21).plusDays(91), List.of(1), LocalTime.of(8, 0), LocalTime.of(12, 0), 30, 1),
                1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("DATE_RANGE_TOO_LONG");

        // Updating a past slot -> 400 PAST_SLOT_IMMUTABLE
        DoctorSchedule pastSchedule = DoctorSchedule.builder()
                .id(105L).doctor(activeDoctor).workDate(LocalDate.of(2026, 12, 20))
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(10, 0)).build();
        TimeSlot pastSlot = TimeSlot.builder()
                .id(505L).schedule(pastSchedule).doctor(activeDoctor)
                .slotDate(LocalDate.of(2026, 12, 20)).startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(9, 30))
                .maxPatients(1).bookedCount(0).status(TimeSlotStatus.AVAILABLE).build();
        when(doctorScheduleRepository.findById(105L)).thenReturn(Optional.of(pastSchedule));
        when(timeSlotRepository.findByIdAndScheduleId(505L, 105L)).thenReturn(Optional.of(pastSlot));

        assertThatThrownBy(() -> service.updateSlotStatus(
                105L, 505L, new UpdateTimeSlotStatusRequest(TimeSlotStatus.BLOCKED), 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo("PAST_SLOT_IMMUTABLE");
    }

    private Doctor sampleDoctor(Long id, DoctorStatus status, UserStatus userStatus, boolean specialtyActive) {
        Specialty specialty = Specialty.builder()
                .id(2L)
                .code("NOI_TIM_MACH")
                .name("Nội Tim mạch")
                .isActive(specialtyActive)
                .build();
        User user = sampleUser(id + 100, "Nguyễn Minh Tuấn", Role.DOCTOR, userStatus);
        return Doctor.builder()
                .id(id)
                .user(user)
                .specialty(specialty)
                .title("ThS.BS")
                .licenseNumber("CCHN-TEST-" + id)
                .yearsOfExperience(10)
                .consultationFee(BigDecimal.valueOf(300000))
                .roomNumber("P.201")
                .status(status)
                .build();
    }

    private User sampleUser(Long id, String fullName, Role role, UserStatus status) {
        return User.builder()
                .id(id)
                .fullName(fullName)
                .email("user" + id + "@clinic.vn")
                .phone("0901234567")
                .passwordHash("hashed")
                .role(role)
                .status(status)
                .build();
    }
}
