package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.doctor.DoctorSummaryResponse;
import com.clinic.booking.dto.doctor.TimeSlotResponse;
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
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorDirectoryServiceTest {

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private TimeSlotRepository timeSlotRepository;

    // 2026-12-20 08:15:00 Asia/Ho_Chi_Minh (+07:00)
    private final Clock fixedClock = Clock.fixed(
            Instant.parse("2026-12-20T01:15:00Z"),
            TimeConfig.CLINIC_ZONE
    );

    private DoctorDirectoryService doctorDirectoryService;

    @BeforeEach
    void setUp() {
        doctorDirectoryService = new DoctorDirectoryService(doctorRepository, timeSlotRepository, fixedClock);
    }

    @Test
    void searchActiveDoctors_withoutDate_returnsActiveDoctorsWith30DayBookableCounts() {
        Doctor docA = buildDoctor(1L, "Nguyễn Văn An", 10L, "INTERNAL_MEDICINE", "Nội Tổng quát");
        Doctor docB = buildDoctor(2L, "Trần Thị Bình", 11L, "CARDIOLOGY", "Nội Tim mạch");

        LocalDate today = LocalDate.of(2026, 12, 20);
        when(doctorRepository.searchActiveDoctors(null, null)).thenReturn(List.of(docA, docB));
        when(timeSlotRepository.findAvailableByDoctorIdsAndSlotDateBetween(
                List.of(1L, 2L), today, today.plusDays(30)
        )).thenReturn(List.of(
                // Too soon (< 2h from 08:15 -> 10:15): excluded for patient
                buildSlot(101L, docA, today, LocalTime.of(9, 30), LocalTime.of(10, 0), 1, 0, TimeSlotStatus.AVAILABLE),
                // Valid (>= 2h from 08:15): included
                buildSlot(102L, docA, today, LocalTime.of(10, 30), LocalTime.of(11, 0), 1, 0, TimeSlotStatus.AVAILABLE),
                // Valid tomorrow: included
                buildSlot(103L, docA, today.plusDays(1), LocalTime.of(8, 0), LocalTime.of(8, 30), 2, 1, TimeSlotStatus.AVAILABLE)
        ));

        DoctorDirectoryService.DoctorSearchResult result = doctorDirectoryService.searchActiveDoctors(
                null, null, null, null, null, false
        );

        assertThat(result.totalCount()).isEqualTo(2);
        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).fullName()).isEqualTo("Nguyễn Văn An");
        assertThat(result.items().get(0).availableSlotsCount()).isEqualTo(2);
        assertThat(result.items().get(1).fullName()).isEqualTo("Trần Thị Bình");
        assertThat(result.items().get(1).availableSlotsCount()).isZero();
    }

    @Test
    void searchActiveDoctors_withDate_filtersOnlyDoctorsHavingBookableSlotsOnThatDate() {
        Doctor docA = buildDoctor(1L, "Nguyễn Văn An", 10L, "INTERNAL_MEDICINE", "Nội Tổng quát");
        Doctor docB = buildDoctor(2L, "Trần Thị Bình", 11L, "CARDIOLOGY", "Nội Tim mạch");
        LocalDate tomorrow = LocalDate.of(2026, 12, 21);

        when(doctorRepository.searchActiveDoctors(null, null)).thenReturn(List.of(docA, docB));
        when(timeSlotRepository.findAvailableByDoctorIdsAndSlotDateBetween(
                List.of(1L, 2L), tomorrow, tomorrow
        )).thenReturn(List.of(
                buildSlot(201L, docB, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), 1, 0, TimeSlotStatus.AVAILABLE)
        ));

        DoctorDirectoryService.DoctorSearchResult result = doctorDirectoryService.searchActiveDoctors(
                null, null, tomorrow, null, null, false
        );

        assertThat(result.totalCount()).isEqualTo(1);
        assertThat(result.items()).extracting(DoctorSummaryResponse::id).containsExactly(2L);
        assertThat(result.items().get(0).availableSlotsCount()).isEqualTo(1);
    }

    @Test
    void searchActiveDoctors_withPagination_slicesCorrectlyAndKeepsTotalCount() {
        Doctor docA = buildDoctor(1L, "Bác sĩ A", 10L, "ENT", "Tai Mũi Họng");
        Doctor docB = buildDoctor(2L, "Bác sĩ B", 10L, "ENT", "Tai Mũi Họng");
        Doctor docC = buildDoctor(3L, "Bác sĩ C", 10L, "ENT", "Tai Mũi Họng");

        when(doctorRepository.searchActiveDoctors(10L, null)).thenReturn(List.of(docA, docB, docC));
        when(timeSlotRepository.findAvailableByDoctorIdsAndSlotDateBetween(any(), any(), any()))
                .thenReturn(List.of());

        DoctorDirectoryService.DoctorSearchResult page0 = doctorDirectoryService.searchActiveDoctors(
                10L, null, null, 0, 2, false
        );
        DoctorDirectoryService.DoctorSearchResult page1 = doctorDirectoryService.searchActiveDoctors(
                10L, null, null, 1, 2, false
        );
        DoctorDirectoryService.DoctorSearchResult pageOutOfRange = doctorDirectoryService.searchActiveDoctors(
                10L, null, null, 5, 2, false
        );

        assertThat(page0.totalCount()).isEqualTo(3);
        assertThat(page0.items()).extracting(DoctorSummaryResponse::id).containsExactly(1L, 2L);

        assertThat(page1.totalCount()).isEqualTo(3);
        assertThat(page1.items()).extracting(DoctorSummaryResponse::id).containsExactly(3L);

        assertThat(pageOutOfRange.totalCount()).isEqualTo(3);
        assertThat(pageOutOfRange.items()).isEmpty();
    }

    @Test
    void searchActiveDoctors_rejectsPastDate_tooLongKeyword_andInvalidPagination() {
        LocalDate yesterday = LocalDate.of(2026, 12, 19);

        assertThatThrownBy(() -> doctorDirectoryService.searchActiveDoctors(null, null, yesterday, null, null, false))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PAST_DATE_NOT_ALLOWED");

        String longKeyword = "a".repeat(101);
        assertThatThrownBy(() -> doctorDirectoryService.searchActiveDoctors(null, longKeyword, null, null, null, false))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_KEYWORD");

        assertThatThrownBy(() -> doctorDirectoryService.searchActiveDoctors(null, null, null, -1, 10, false))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_PAGINATION");

        assertThatThrownBy(() -> doctorDirectoryService.searchActiveDoctors(null, null, null, 0, 101, false))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_PAGINATION");

        verifyNoInteractions(doctorRepository, timeSlotRepository);
    }

    @Test
    void getAvailableSlots_patientMode_enforcesBr08LeadTime2HoursAnd30DayWindow() {
        Doctor docA = buildDoctor(1L, "Nguyễn Văn An", 10L, "INTERNAL_MEDICINE", "Nội Tổng quát");
        LocalDate today = LocalDate.of(2026, 12, 20);
        when(doctorRepository.findActiveById(1L)).thenReturn(Optional.of(docA));

        // Now is 08:15 -> minimum startTime for patient is 10:15
        when(timeSlotRepository.findAvailableByDoctorIdAndSlotDate(1L, today)).thenReturn(List.of(
                buildSlot(1L, docA, today, LocalTime.of(10, 0), LocalTime.of(10, 30), 1, 0, TimeSlotStatus.AVAILABLE), // 1h45m -> excluded
                buildSlot(2L, docA, today, LocalTime.of(10, 14), LocalTime.of(10, 44), 1, 0, TimeSlotStatus.AVAILABLE), // 1h59m -> excluded
                buildSlot(3L, docA, today, LocalTime.of(10, 15), LocalTime.of(10, 45), 1, 0, TimeSlotStatus.AVAILABLE), // exact 2h00m -> included
                buildSlot(4L, docA, today, LocalTime.of(11, 0), LocalTime.of(11, 30), 1, 1, TimeSlotStatus.AVAILABLE), // full capacity -> excluded
                buildSlot(5L, docA, today, LocalTime.of(11, 30), LocalTime.of(12, 0), 1, 0, TimeSlotStatus.BLOCKED) // blocked -> excluded
        ));

        List<TimeSlotResponse> todaySlots = doctorDirectoryService.getAvailableSlots(1L, today, false);
        assertThat(todaySlots).extracting(TimeSlotResponse::id).containsExactly(3L);

        // Day +31 exceeds 30-day patient window -> empty list
        List<TimeSlotResponse> day31Slots = doctorDirectoryService.getAvailableSlots(1L, today.plusDays(31), false);
        assertThat(day31Slots).isEmpty();
    }

    @Test
    void getAvailableSlots_walkInMode_allowsSlotsUntilEndTime() {
        Doctor docA = buildDoctor(1L, "Nguyễn Văn An", 10L, "INTERNAL_MEDICINE", "Nội Tổng quát");
        LocalDate today = LocalDate.of(2026, 12, 20);
        when(doctorRepository.findActiveById(1L)).thenReturn(Optional.of(docA));

        // Now is 08:15 -> walk-in allows any AVAILABLE slot whose endTime > 08:15
        when(timeSlotRepository.findAvailableByDoctorIdAndSlotDate(1L, today)).thenReturn(List.of(
                buildSlot(1L, docA, today, LocalTime.of(7, 30), LocalTime.of(8, 0), 1, 0, TimeSlotStatus.AVAILABLE),  // ended -> excluded
                buildSlot(2L, docA, today, LocalTime.of(8, 0), LocalTime.of(8, 30), 1, 0, TimeSlotStatus.AVAILABLE),  // ongoing (end 08:30 > 08:15) -> included
                buildSlot(3L, docA, today, LocalTime.of(8, 30), LocalTime.of(9, 0), 1, 0, TimeSlotStatus.AVAILABLE)   // < 2h -> included for walk-in
        ));

        List<TimeSlotResponse> slots = doctorDirectoryService.getAvailableSlots(1L, today, true);
        assertThat(slots).extracting(TimeSlotResponse::id).containsExactly(2L, 3L);
    }

    @Test
    void getActiveDoctorById_whenNotFoundOrInactive_throwsResourceNotFound() {
        when(doctorRepository.findActiveById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> doctorDirectoryService.getActiveDoctorById(999L, false))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasFieldOrPropertyWithValue("errorCode", "RESOURCE_NOT_FOUND");
    }

    private Doctor buildDoctor(Long id, String fullName, Long specialtyId, String specialtyCode, String specialtyName) {
        User user = User.builder()
                .id(id + 100)
                .email("doc" + id + "@clinic.local")
                .passwordHash("hash")
                .fullName(fullName)
                .phone("090200000" + id)
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();

        Specialty specialty = Specialty.builder()
                .id(specialtyId)
                .code(specialtyCode)
                .name(specialtyName)
                .description("Mô tả chuyên khoa " + specialtyName)
                .isActive(true)
                .build();

        return Doctor.builder()
                .id(id)
                .user(user)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("CCHN-TEST-" + id)
                .yearsOfExperience(10)
                .consultationFee(new BigDecimal("300000.00"))
                .roomNumber("P.10" + id)
                .bio("Tiểu sử bác sĩ " + fullName)
                .status(DoctorStatus.ACTIVE)
                .build();
    }

    private TimeSlot buildSlot(
            Long id,
            Doctor doctor,
            LocalDate slotDate,
            LocalTime startTime,
            LocalTime endTime,
            int maxPatients,
            int bookedCount,
            TimeSlotStatus status
    ) {
        DoctorSchedule schedule = DoctorSchedule.builder()
                .id(id + 1000)
                .doctor(doctor)
                .workDate(slotDate)
                .startTime(startTime)
                .endTime(endTime)
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(maxPatients)
                .build();

        return TimeSlot.builder()
                .id(id)
                .schedule(schedule)
                .doctor(doctor)
                .slotDate(slotDate)
                .startTime(startTime)
                .endTime(endTime)
                .maxPatients(maxPatients)
                .bookedCount(bookedCount)
                .status(status)
                .version(0L)
                .build();
    }
}
