package com.clinic.booking.controller;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.entity.Doctor;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class DoctorScheduleControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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

    private final List<Long> createdDoctorIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdSpecialtyIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long doctorId : createdDoctorIds) {
            jdbcTemplate.update("DELETE FROM doctor_leaves WHERE doctor_id = ?", doctorId);
            jdbcTemplate.update("DELETE FROM time_slots WHERE doctor_id = ?", doctorId);
            jdbcTemplate.update("DELETE FROM doctor_schedules WHERE doctor_id = ?", doctorId);
            doctorRepository.findById(doctorId).ifPresent(doctorRepository::delete);
        }
        createdDoctorIds.clear();

        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", userId);
            userRepository.findById(userId).ifPresent(userRepository::delete);
        }
        createdUserIds.clear();

        for (Long specialtyId : createdSpecialtyIds) {
            specialtyRepository.findById(specialtyId).ifPresent(specialtyRepository::delete);
        }
        createdSpecialtyIds.clear();
    }

    @Test
    void tc05_createSingleShift_rejectsOverlap_andAllowsAdjacentShift() throws Exception {
        Specialty specialty = createSpecialty("T13_CARDIO", "Tim mạch T13", true);
        Doctor doctor = createDoctor(specialty, "Bác sĩ Tuấn T13", "CCHN-T13-001", DoctorStatus.ACTIVE);
        String adminToken = bearerFor(createUser("admin-t13-1@clinic.vn", Role.ADMIN));
        String receptionistToken = bearerFor(createUser("rc-t13-1@clinic.vn", Role.RECEPTIONIST));
        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);

        // 1. FR-SCH-01 AC-1 & TC-05: Tạo ca 08:00-12:00 (30p, max 1) -> 8 slots liên tiếp
        String morningBody = """
                {
                  "doctorId": %d,
                  "mode": "SINGLE",
                  "workDate": "%s",
                  "startTime": "08:00",
                  "endTime": "12:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """.formatted(doctor.getId(), tomorrow);

        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(morningBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalGeneratedSlots").value(8))
                .andExpect(jsonPath("$.schedules", hasSize(1)))
                .andExpect(jsonPath("$.schedules[0].generatedSlotCount").value(8))
                .andExpect(jsonPath("$.schedules[0].availableSlotCount").value(8))
                .andExpect(jsonPath("$.schedules[0].slots", hasSize(8)))
                .andExpect(jsonPath("$.schedules[0].slots[0].startTime").value("08:00:00"))
                .andExpect(jsonPath("$.schedules[0].slots[0].endTime").value("08:30:00"))
                .andExpect(jsonPath("$.schedules[0].slots[7].startTime").value("11:30:00"))
                .andExpect(jsonPath("$.schedules[0].slots[7].endTime").value("12:00:00"));

        // 2. FR-SCH-01 AC-2 & TC-05 & BR-07: Tạo ca giao nhau 11:00-14:00 -> 409 Conflict
        String overlapBody = """
                {
                  "doctorId": %d,
                  "mode": "SINGLE",
                  "workDate": "%s",
                  "startTime": "11:00",
                  "endTime": "14:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """.formatted(doctor.getId(), tomorrow);

        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(overlapBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SCHEDULE_OVERLAP"));

        // 3. Ca liền kề 12:00-16:00 bởi RECEPTIONIST -> hợp lệ (không giao nhau)
        String adjacentBody = """
                {
                  "doctorId": %d,
                  "mode": "SINGLE",
                  "workDate": "%s",
                  "startTime": "12:00",
                  "endTime": "16:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 2
                }
                """.formatted(doctor.getId(), tomorrow);

        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjacentBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalGeneratedSlots").value(8))
                .andExpect(jsonPath("$.schedules[0].maxPatientsPerSlot").value(2));

        // 4. GET /api/v1/schedules trả đủ 2 ca sắp theo startTime ASC
        mockMvc.perform(get("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .param("doctorId", doctor.getId().toString())
                        .param("workDate", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].startTime").value("08:00:00"))
                .andExpect(jsonPath("$[1].startTime").value("12:00:00"));
    }

    @Test
    void createRangeSchedule_byDaysOfWeek_isAtomicWhenAnyDateOverlaps() throws Exception {
        Specialty specialty = createSpecialty("T13_ENT", "Tai Mũi Họng T13", true);
        Doctor doctor = createDoctor(specialty, "Bác sĩ Lan T13", "CCHN-T13-002", DoctorStatus.ACTIVE);
        String adminToken = bearerFor(createUser("admin-t13-2@clinic.vn", Role.ADMIN));

        LocalDate nextMonday = LocalDate.now(TimeConfig.CLINIC_ZONE)
                .plusDays(1)
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        LocalDate nextSunday = nextMonday.plusDays(6);

        // Tạo lịch lặp T2 (1), T4 (3), T6 (5) -> 3 ca * 4 slot = 12 slot
        String rangeBody = """
                {
                  "doctorId": %d,
                  "mode": "RANGE",
                  "workDate": "%s",
                  "toDate": "%s",
                  "daysOfWeek": [1, 3, 5],
                  "startTime": "08:00",
                  "endTime": "10:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """.formatted(doctor.getId(), nextMonday, nextSunday);

        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rangeBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.schedules", hasSize(3)))
                .andExpect(jsonPath("$.totalGeneratedSlots").value(12));

        // Thử tạo lặp T3 (2) và T4 (3) trùng ca T4 -> phải 409 và KHÔNG tạo ca T3 (atomic)
        String conflictingRangeBody = """
                {
                  "doctorId": %d,
                  "mode": "RANGE",
                  "workDate": "%s",
                  "toDate": "%s",
                  "daysOfWeek": [2, 3],
                  "startTime": "09:00",
                  "endTime": "11:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """.formatted(doctor.getId(), nextMonday, nextSunday);

        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(conflictingRangeBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SCHEDULE_OVERLAP"));

        assertThat(doctorScheduleRepository.findByDoctorIdAndWorkDateOrderByStartTimeAsc(
                doctor.getId(), nextMonday.plusDays(1))).isEmpty();
    }

    @Test
    void createSchedule_rejectsWhenOverlappingApprovedLeave() throws Exception {
        Specialty specialty = createSpecialty("T13_DERM", "Da liễu T13", true);
        Doctor doctor = createDoctor(specialty, "Bác sĩ Hùng T13", "CCHN-T13-003", DoctorStatus.ACTIVE);
        User admin = createUser("admin-t13-3@clinic.vn", Role.ADMIN);
        String adminToken = bearerFor(admin);
        LocalDate targetDate = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(2);

        // Chèn lịch nghỉ APPROVED trong DB từ 13:00 đến 17:00
        jdbcTemplate.update(
                """
                INSERT INTO doctor_leaves (doctor_id, start_datetime, end_datetime, leave_type, reason, status, approved_by)
                VALUES (?, ?, ?, 'PLANNED', 'Nghỉ hội thảo chuyên ngành', 'APPROVED', ?)
                """,
                doctor.getId(),
                Timestamp.valueOf(LocalDateTime.of(targetDate, LocalTime.of(13, 0))),
                Timestamp.valueOf(LocalDateTime.of(targetDate, LocalTime.of(17, 0))),
                admin.getId()
        );

        String body = """
                {
                  "doctorId": %d,
                  "mode": "SINGLE",
                  "workDate": "%s",
                  "startTime": "14:00",
                  "endTime": "16:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """.formatted(doctor.getId(), targetDate);

        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("OVERLAPS_APPROVED_LEAVE"));
    }

    @Test
    void updateSlotStatus_manualBlockUnblock_andRejectsBookedSlot() throws Exception {
        Specialty specialty = createSpecialty("T13_PED", "Nhi khoa T13", true);
        Doctor doctor = createDoctor(specialty, "Bác sĩ Mai T13", "CCHN-T13-004", DoctorStatus.ACTIVE);
        String receptionistToken = bearerFor(createUser("rc-t13-4@clinic.vn", Role.RECEPTIONIST));
        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);

        String createBody = """
                {
                  "doctorId": %d,
                  "mode": "SINGLE",
                  "workDate": "%s",
                  "startTime": "08:00",
                  "endTime": "09:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """.formatted(doctor.getId(), tomorrow);

        MvcResult result = mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        long scheduleId = root.at("/schedules/0/id").asLong();
        long firstSlotId = root.at("/schedules/0/slots/0/id").asLong();
        long secondSlotId = root.at("/schedules/0/slots/1/id").asLong();

        // Khóa thủ công slot trống (FR-SCH-01 A1)
        mockMvc.perform(patch("/api/v1/schedules/{scheduleId}/slots/{slotId}/status", scheduleId, firstSlotId)
                        .header(HttpHeaders.AUTHORIZATION, receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"BLOCKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        // Mở khóa lại slot trống
        mockMvc.perform(patch("/api/v1/schedules/{scheduleId}/slots/{slotId}/status", scheduleId, firstSlotId)
                        .header(HttpHeaders.AUTHORIZATION, receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"AVAILABLE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AVAILABLE"));

        // Đánh dấu slot 2 đã có người đặt -> không cho khóa thủ công
        TimeSlot secondSlot = timeSlotRepository.findById(secondSlotId).orElseThrow();
        secondSlot.setBookedCount(1);
        secondSlot.setStatus(TimeSlotStatus.FULL);
        timeSlotRepository.save(secondSlot);

        mockMvc.perform(patch("/api/v1/schedules/{scheduleId}/slots/{slotId}/status", scheduleId, secondSlotId)
                        .header(HttpHeaders.AUTHORIZATION, receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"BLOCKED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SLOT_HAS_BOOKINGS"));
    }

    @Test
    void validationAndRbac_enforcedAcrossFourRoles() throws Exception {
        Specialty specialty = createSpecialty("T13_RBAC", "Nội tổng quát T13", true);
        Doctor doctor = createDoctor(specialty, "Bác sĩ Bình T13", "CCHN-T13-005", DoctorStatus.ACTIVE);
        String adminToken = bearerFor(createUser("admin-t13-5@clinic.vn", Role.ADMIN));
        String doctorToken = bearerFor(createUser("doc-t13-5@clinic.vn", Role.DOCTOR));
        String patientToken = bearerFor(createUser("pat-t13-5@clinic.vn", Role.PATIENT));

        LocalDate yesterday = LocalDate.now(TimeConfig.CLINIC_ZONE).minusDays(1);
        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);

        String validBody = """
                {
                  "doctorId": %d,
                  "mode": "SINGLE",
                  "workDate": "%s",
                  "startTime": "08:00",
                  "endTime": "10:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """.formatted(doctor.getId(), tomorrow);

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/v1/schedules"))
                .andExpect(status().isUnauthorized());

        // PATIENT -> 403 on GET & POST
        mockMvc.perform(get("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, patientToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isForbidden());

        // DOCTOR -> 200 on GET, 403 on POST
        mockMvc.perform(get("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, doctorToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isForbidden());

        // Past date (E3) -> 400
        String pastDateBody = """
                {
                  "doctorId": %d,
                  "mode": "SINGLE",
                  "workDate": "%s",
                  "startTime": "08:00",
                  "endTime": "10:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """.formatted(doctor.getId(), yesterday);

        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pastDateBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PAST_DATE_NOT_ALLOWED"));

        // maxPatientsPerSlot = 4 -> 400 VALIDATION_ERROR
        String invalidMaxBody = """
                {
                  "doctorId": %d,
                  "mode": "SINGLE",
                  "workDate": "%s",
                  "startTime": "08:00",
                  "endTime": "10:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 4
                }
                """.formatted(doctor.getId(), tomorrow);

        mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidMaxBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
    }

    private Specialty createSpecialty(String code, String name, boolean active) {
        Specialty saved = specialtyRepository.save(Specialty.builder()
                .code(code)
                .name(name)
                .description("Mô tả chuyên khoa kiểm thử " + name)
                .isActive(active)
                .build());
        createdSpecialtyIds.add(saved.getId());
        return saved;
    }

    private Doctor createDoctor(Specialty specialty, String fullName, String licenseNumber, DoctorStatus status) {
        User doctorUser = userRepository.save(User.builder()
                .fullName(fullName)
                .email(licenseNumber.toLowerCase() + "@clinic.vn")
                .phone("0909888777")
                .passwordHash(passwordEncoder.encode("Clinic@2026"))
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(doctorUser.getId());

        Doctor saved = doctorRepository.save(Doctor.builder()
                .user(doctorUser)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber(licenseNumber)
                .yearsOfExperience(9)
                .consultationFee(BigDecimal.valueOf(250000))
                .roomNumber("P.305")
                .bio("Bác sĩ kiểm thử T13")
                .status(status)
                .build());
        createdDoctorIds.add(saved.getId());
        return saved;
    }

    private User createUser(String email, Role role) {
        User saved = userRepository.save(User.builder()
                .fullName("User " + role.name())
                .email(email)
                .phone("0901112233")
                .passwordHash(passwordEncoder.encode("Clinic@2026"))
                .role(role)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(saved.getId());
        return saved;
    }

    private String bearerFor(User user) {
        return "Bearer " + jwtService.generateAccessToken(user);
    }
}
