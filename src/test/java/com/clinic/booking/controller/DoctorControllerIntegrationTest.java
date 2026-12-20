package com.clinic.booking.controller;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.TimeSlotStatus;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.DoctorScheduleRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class DoctorControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SpecialtyRepository specialtyRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorScheduleRepository doctorScheduleRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private final List<Long> createdSlotIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();
    private final List<Long> createdDoctorIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdSpecialtyIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long id : createdSlotIds) {
            timeSlotRepository.findById(id).ifPresent(timeSlotRepository::delete);
        }
        createdSlotIds.clear();

        for (Long id : createdScheduleIds) {
            doctorScheduleRepository.findById(id).ifPresent(doctorScheduleRepository::delete);
        }
        createdScheduleIds.clear();

        for (Long id : createdDoctorIds) {
            doctorRepository.findById(id).ifPresent(doctorRepository::delete);
        }
        createdDoctorIds.clear();

        for (Long id : createdUserIds) {
            userRepository.findById(id).ifPresent(userRepository::delete);
        }
        createdUserIds.clear();

        for (Long id : createdSpecialtyIds) {
            specialtyRepository.findById(id).ifPresent(specialtyRepository::delete);
        }
        createdSpecialtyIds.clear();
    }

    @Test
    void searchDoctors_bySpecialty_onlyReturnsActiveDoctorsInActiveSpecialty() throws Exception {
        // FR-DOC-03 AC-1 & BR-06: 2 ACTIVE + 1 INACTIVE doctor + 1 LOCKED user in same specialty
        Specialty entSpecialty = createSpecialty("TEST_ENT_T12", "Tai Mũi Họng T12", true);
        Doctor active1 = createDoctor(entSpecialty, "Bác sĩ Hùng T12", "CCHN-T12-001", DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        Doctor active2 = createDoctor(entSpecialty, "Bác sĩ Lan T12", "CCHN-T12-002", DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        createDoctor(entSpecialty, "Bác sĩ Nghỉ T12", "CCHN-T12-003", DoctorStatus.INACTIVE, UserStatus.ACTIVE);
        createDoctor(entSpecialty, "Bác sĩ Khóa T12", "CCHN-T12-004", DoctorStatus.ACTIVE, UserStatus.INACTIVE);

        Specialty inactiveSpecialty = createSpecialty("TEST_OFF_T12", "Chuyên khoa Tắt T12", false);
        createDoctor(inactiveSpecialty, "Bác sĩ Khoa Tắt T12", "CCHN-T12-005", DoctorStatus.ACTIVE, UserStatus.ACTIVE);

        mockMvc.perform(get("/api/v1/doctors")
                        .param("specialtyId", entSpecialty.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "2"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].id", contains(active1.getId().intValue(), active2.getId().intValue())))
                .andExpect(jsonPath("$[0].specialtyCode").value("TEST_ENT_T12"))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));

        // Doctors belonging to INACTIVE specialty must not appear
        mockMvc.perform(get("/api/v1/doctors")
                        .param("specialtyId", inactiveSpecialty.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "0"))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void searchDoctors_byKeyword_date_andPagination() throws Exception {
        Specialty specialty = createSpecialty("TEST_NEURO_T12", "Thần kinh T12", true);
        Doctor docWithSlots = createDoctor(specialty, "Đỗ Quang Minh T12", "CCHN-T12-010", DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        Doctor docWithoutSlots = createDoctor(specialty, "Đỗ Quang Nam T12", "CCHN-T12-011", DoctorStatus.ACTIVE, UserStatus.ACTIVE);

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        DoctorSchedule schedule = createSchedule(docWithSlots, tomorrow, LocalTime.of(8, 0), LocalTime.of(9, 30));
        createSlot(schedule, docWithSlots, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), 1, 0, TimeSlotStatus.AVAILABLE);
        createSlot(schedule, docWithSlots, tomorrow, LocalTime.of(8, 30), LocalTime.of(9, 0), 1, 1, TimeSlotStatus.FULL);
        createSlot(schedule, docWithSlots, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 0, TimeSlotStatus.AVAILABLE);

        // Filter by date -> only docWithSlots appears with availableSlotsCount = 2
        mockMvc.perform(get("/api/v1/doctors")
                        .param("specialtyId", specialty.getId().toString())
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "1"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(docWithSlots.getId()))
                .andExpect(jsonPath("$[0].availableSlotsCount").value(2));

        // Filter by keyword + pagination (2 doctors match "Đỗ Quang", page=0&size=1 returns first)
        mockMvc.perform(get("/api/v1/doctors")
                        .param("keyword", "Đỗ Quang")
                        .param("page", "0")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "2"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(docWithSlots.getId()));

        mockMvc.perform(get("/api/v1/doctors")
                        .param("keyword", "Đỗ Quang")
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "2"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(docWithoutSlots.getId()));
    }

    @Test
    void getDoctorById_returnsActiveDoctorDetails_andReturns404ForInactiveDoctor() throws Exception {
        Specialty specialty = createSpecialty("TEST_CARDIO_T12", "Tim mạch T12", true);
        Doctor activeDoc = createDoctor(specialty, "Lê Hoàng Anh T12", "CCHN-T12-020", DoctorStatus.ACTIVE, UserStatus.ACTIVE);
        Doctor inactiveDoc = createDoctor(specialty, "Lê Hoàng Ẩn T12", "CCHN-T12-021", DoctorStatus.INACTIVE, UserStatus.ACTIVE);

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        DoctorSchedule schedule = createSchedule(activeDoc, tomorrow, LocalTime.of(14, 0), LocalTime.of(15, 0));
        createSlot(schedule, activeDoc, tomorrow, LocalTime.of(14, 0), LocalTime.of(14, 30), 1, 0, TimeSlotStatus.AVAILABLE);

        mockMvc.perform(get("/api/v1/doctors/{id}", activeDoc.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(activeDoc.getId()))
                .andExpect(jsonPath("$.fullName").value("Lê Hoàng Anh T12"))
                .andExpect(jsonPath("$.title").value("BS.CKI"))
                .andExpect(jsonPath("$.specialtyId").value(specialty.getId()))
                .andExpect(jsonPath("$.specialtyCode").value("TEST_CARDIO_T12"))
                .andExpect(jsonPath("$.specialtyName").value("Tim mạch T12"))
                .andExpect(jsonPath("$.licenseNumber").value("CCHN-T12-020"))
                .andExpect(jsonPath("$.availableSlotsCount").value(1));

        mockMvc.perform(get("/api/v1/doctors/{id}", inactiveDoc.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void getDoctorSlots_filtersOnlyAvailableBookableSlots_andEnforcesBr08ByRole() throws Exception {
        // FR-DOC-03 AC-2 & BR-08
        Specialty specialty = createSpecialty("TEST_DERM_T12", "Da liễu T12", true);
        Doctor doctor = createDoctor(specialty, "Phạm Minh Châu T12", "CCHN-T12-030", DoctorStatus.ACTIVE, UserStatus.ACTIVE);

        LocalDate today = LocalDate.now(TimeConfig.CLINIC_ZONE);
        LocalDate tomorrow = today.plusDays(1);
        DoctorSchedule tomorrowSchedule = createSchedule(doctor, tomorrow, LocalTime.of(8, 0), LocalTime.of(10, 0));

        TimeSlot slotAvailable1 = createSlot(tomorrowSchedule, doctor, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), 1, 0, TimeSlotStatus.AVAILABLE);
        createSlot(tomorrowSchedule, doctor, tomorrow, LocalTime.of(8, 30), LocalTime.of(9, 0), 1, 1, TimeSlotStatus.FULL);
        createSlot(tomorrowSchedule, doctor, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 0, TimeSlotStatus.BLOCKED);
        TimeSlot slotAvailable2 = createSlot(tomorrowSchedule, doctor, tomorrow, LocalTime.of(9, 30), LocalTime.of(10, 0), 2, 1, TimeSlotStatus.AVAILABLE);

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(slotAvailable1.getId()))
                .andExpect(jsonPath("$[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$[0].bookedCount").value(0))
                .andExpect(jsonPath("$[1].id").value(slotAvailable2.getId()))
                .andExpect(jsonPath("$[1].bookedCount").value(1))
                .andExpect(jsonPath("$[1].maxPatients").value(2));

        // Slot on day +31: hidden for public/patient (BR-08 max 30 days), visible for RECEPTIONIST
        LocalDate day31 = today.plusDays(31);
        DoctorSchedule farSchedule = createSchedule(doctor, day31, LocalTime.of(8, 0), LocalTime.of(8, 30));
        TimeSlot farSlot = createSlot(farSchedule, doctor, day31, LocalTime.of(8, 0), LocalTime.of(8, 30), 1, 0, TimeSlotStatus.AVAILABLE);

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", day31.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        String receptionistToken = issueAccessToken("reception@clinic.local");
        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken)
                        .param("date", day31.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(farSlot.getId()));
    }

    @Test
    void validationErrors_return400BadRequest() throws Exception {
        Doctor seededDoctor = doctorRepository.findAll().stream().findFirst().orElseThrow();
        LocalDate yesterday = LocalDate.now(TimeConfig.CLINIC_ZONE).minusDays(1);

        mockMvc.perform(get("/api/v1/doctors")
                        .param("date", yesterday.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PAST_DATE_NOT_ALLOWED"));

        mockMvc.perform(get("/api/v1/doctors")
                        .param("keyword", "x".repeat(101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_KEYWORD"));

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", seededDoctor.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MISSING_PARAMETER"));

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", seededDoctor.getId())
                        .param("date", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PARAMETER"));

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", seededDoctor.getId())
                        .param("date", yesterday.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PAST_DATE_NOT_ALLOWED"));
    }

    private Specialty createSpecialty(String code, String name, boolean isActive) {
        Specialty saved = specialtyRepository.save(Specialty.builder()
                .code(code)
                .name(name)
                .description("Mô tả chuyên khoa phục vụ kiểm thử tích hợp Task T12.")
                .isActive(isActive)
                .build());
        createdSpecialtyIds.add(saved.getId());
        return saved;
    }

    private Doctor createDoctor(
            Specialty specialty,
            String fullName,
            String licenseNumber,
            DoctorStatus doctorStatus,
            UserStatus userStatus
    ) {
        String email = licenseNumber.toLowerCase().replace("-", "") + "@clinic.local";
        User user = userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName(fullName)
                .phone("0909" + String.format("%06d", Math.abs(licenseNumber.hashCode()) % 1000000))
                .role(Role.DOCTOR)
                .status(userStatus)
                .build());
        createdUserIds.add(user.getId());

        Doctor doctor = doctorRepository.save(Doctor.builder()
                .user(user)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber(licenseNumber)
                .yearsOfExperience(10)
                .consultationFee(new BigDecimal("300000.00"))
                .roomNumber("P.301")
                .bio("Bác sĩ chuyên khoa giàu kinh nghiệm.")
                .status(doctorStatus)
                .build());
        createdDoctorIds.add(doctor.getId());
        return doctor;
    }

    private DoctorSchedule createSchedule(Doctor doctor, LocalDate workDate, LocalTime start, LocalTime end) {
        DoctorSchedule saved = doctorScheduleRepository.save(DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(workDate)
                .startTime(start)
                .endTime(end)
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(1)
                .build());
        createdScheduleIds.add(saved.getId());
        return saved;
    }

    private TimeSlot createSlot(
            DoctorSchedule schedule,
            Doctor doctor,
            LocalDate slotDate,
            LocalTime startTime,
            LocalTime endTime,
            int maxPatients,
            int bookedCount,
            TimeSlotStatus status
    ) {
        TimeSlot saved = timeSlotRepository.save(TimeSlot.builder()
                .schedule(schedule)
                .doctor(doctor)
                .slotDate(slotDate)
                .startTime(startTime)
                .endTime(endTime)
                .maxPatients(maxPatients)
                .bookedCount(bookedCount)
                .status(status)
                .build());
        createdSlotIds.add(saved.getId());
        return saved;
    }

    private String issueAccessToken(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return jwtService.generateAccessToken(user);
    }
}
