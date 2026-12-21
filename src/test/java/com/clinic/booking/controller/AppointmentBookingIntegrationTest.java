package com.clinic.booking.controller;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.Notification;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.TimeSlotStatus;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.AppointmentRepository;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.DoctorScheduleRepository;
import com.clinic.booking.repository.NotificationRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
import com.clinic.booking.service.AppointmentNotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T17 (F07): Integration & Multi-thread Concurrency Tests for POST /api/v1/appointments.
 * Verifies FR-BOK-01, BR-08, BR-09, BR-10, TC-07, and TC-08 (double-booking prevention).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AppointmentBookingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private SpecialtyRepository specialtyRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorScheduleRepository doctorScheduleRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private final List<Long> createdAppointmentIds = new ArrayList<>();
    private final List<Long> createdSlotIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();
    private final List<Long> createdDoctorIds = new ArrayList<>();
    private final List<Long> createdPatientIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long slotId : createdSlotIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE appointment_id IN (SELECT id FROM appointments WHERE time_slot_id = ?)", slotId);
            jdbcTemplate.update("DELETE FROM appointments WHERE time_slot_id = ?", slotId);
        }
        for (Long aptId : createdAppointmentIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE appointment_id = ?", aptId);
            jdbcTemplate.update("DELETE FROM appointments WHERE id = ?", aptId);
        }
        for (Long slotId : createdSlotIds) {
            jdbcTemplate.update("DELETE FROM time_slots WHERE id = ?", slotId);
        }
        for (Long scheduleId : createdScheduleIds) {
            jdbcTemplate.update("DELETE FROM doctor_schedules WHERE id = ?", scheduleId);
        }
        for (Long doctorId : createdDoctorIds) {
            jdbcTemplate.update("DELETE FROM doctors WHERE id = ?", doctorId);
        }
        for (Long patientId : createdPatientIds) {
            jdbcTemplate.update("DELETE FROM patients WHERE id = ?", patientId);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdAppointmentIds.clear();
        createdSlotIds.clear();
        createdScheduleIds.clear();
        createdDoctorIds.clear();
        createdPatientIds.clear();
        createdUserIds.clear();
    }

    @Test
    @DisplayName("TC-07 (FR-BOK-01): Patient books available slot -> 201 Created, APT code, PENDING, slot FULL, In-app notification")
    void tc07_patientBooksSlotSuccessfully() throws Exception {
        Patient patient = createPatientWithUser("t17.tc07.patient@clinic.local", "Bệnh nhân TC07");
        Doctor doctor = createActiveDoctor("t17.tc07.doctor@clinic.local", "BS TC07");
        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        TimeSlot slot = createSingleSlot(doctor, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30), 1);

        String token = jwtService.generateAccessToken(patient.getUser());
        UUID aiSessionId = UUID.randomUUID();

        String body = """
                {
                  "doctorId": %d,
                  "timeSlotId": %d,
                  "symptoms": "Đau đầu nhẹ kèm ho khan 2 ngày",
                  "aiSessionId": "%s"
                }
                """.formatted(doctor.getId(), slot.getId(), aiSessionId);

        MvcResult result = mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.appointmentCode").value(org.hamcrest.Matchers.startsWith("APT-")))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.patientId").value(patient.getId()))
                .andExpect(jsonPath("$.doctorId").value(doctor.getId()))
                .andExpect(jsonPath("$.timeSlotId").value(slot.getId()))
                .andExpect(jsonPath("$.symptoms").value("Đau đầu nhẹ kèm ho khan 2 ngày"))
                .andExpect(jsonPath("$.aiSessionId").value(aiSessionId.toString()))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        Long appointmentId = json.get("id").asLong();
        createdAppointmentIds.add(appointmentId);

        TimeSlot updatedSlot = timeSlotRepository.findById(slot.getId()).orElseThrow();
        assertThat(updatedSlot.getBookedCount()).isEqualTo(1);
        assertThat(updatedSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
        assertThat(updatedSlot.getVersion()).isGreaterThanOrEqualTo(1L);

        List<Notification> notifications = notificationRepository.findByAppointmentIdIn(List.of(appointmentId));
        assertThat(notifications).hasSize(1);
        assertThat(notifications.get(0).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_CREATED);
        assertThat(notifications.get(0).getUser().getId()).isEqualTo(patient.getUser().getId());
    }

    @Test
    @DisplayName("FR-BOK-01 A1: Receptionist books walk-in patient -> 201 Created, CONFIRMED immediately")
    void receptionistWalkInBooking_confirmedImmediately() throws Exception {
        User receptionist = createUser("t17.walkin.rc@clinic.local", "Lễ tân T17", Role.RECEPTIONIST);
        Patient walkIn = createWalkInPatient("Khách Walk-in T17");
        Doctor doctor = createActiveDoctor("t17.walkin.doc@clinic.local", "BS Walk-in");

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        TimeSlot slot = createSingleSlot(doctor, tomorrow, LocalTime.of(10, 0), LocalTime.of(10, 30), 1);

        String rcToken = jwtService.generateAccessToken(receptionist);
        String body = """
                {
                  "patientId": %d,
                  "doctorId": %d,
                  "timeSlotId": %d,
                  "symptoms": "Khám tổng quát trực tiếp"
                }
                """.formatted(walkIn.getId(), doctor.getId(), slot.getId());

        MvcResult result = mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rcToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedBy").value(receptionist.getId()))
                .andExpect(jsonPath("$.confirmedAt").isNotEmpty())
                .andReturn();

        createdAppointmentIds.add(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong());
    }

    @Test
    @DisplayName("BR-10 (FR-BOK-01 AC-2): Patient cannot book overlapping time with another doctor & max 3 active appointments")
    void br10_overlapAndMax3ActiveAppointments() throws Exception {
        Patient patient = createPatientWithUser("t17.br10.patient@clinic.local", "Bệnh nhân BR10");
        Doctor doctorA = createActiveDoctor("t17.br10.docA@clinic.local", "BS A");
        Doctor doctorB = createActiveDoctor("t17.br10.docB@clinic.local", "BS B");

        LocalDate baseDate = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(2);
        TimeSlot slotA1 = createSingleSlot(doctorA, baseDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 1);
        TimeSlot slotB1SameTime = createSingleSlot(doctorB, baseDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 1);
        TimeSlot slotA2 = createSingleSlot(doctorA, baseDate, LocalTime.of(10, 0), LocalTime.of(10, 30), 1);
        TimeSlot slotA3 = createSingleSlot(doctorA, baseDate, LocalTime.of(11, 0), LocalTime.of(11, 30), 1);
        TimeSlot slotA4 = createSingleSlot(doctorA, baseDate, LocalTime.of(14, 0), LocalTime.of(14, 30), 1);

        String token = jwtService.generateAccessToken(patient.getUser());

        // Booking #1 (09:00-09:30 with doctorA) -> 201
        bookAndTrack(token, doctorA.getId(), slotA1.getId());

        // Overlapping booking (09:00-09:30 with doctorB) -> 400 PATIENT_TIME_CONFLICT
        mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorId": %d, "timeSlotId": %d}
                                """.formatted(doctorB.getId(), slotB1SameTime.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PATIENT_TIME_CONFLICT"));

        // Booking #2 & #3 -> 201
        bookAndTrack(token, doctorA.getId(), slotA2.getId());
        bookAndTrack(token, doctorA.getId(), slotA3.getId());

        // Booking #4 -> 400 MAX_ACTIVE_APPOINTMENTS_EXCEEDED
        mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorId": %d, "timeSlotId": %d}
                                """.formatted(doctorA.getId(), slotA4.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MAX_ACTIVE_APPOINTMENTS_EXCEEDED"));
    }

    @Test
    @DisplayName("BR-08 & RBAC: Reject too-far booking (>30 days) for PATIENT; reject DOCTOR/ADMIN/unauthenticated")
    void br08AndRbacGuards() throws Exception {
        Patient patient = createPatientWithUser("t17.rbac.patient@clinic.local", "Bệnh nhân RBAC");
        Doctor doctor = createActiveDoctor("t17.rbac.doc@clinic.local", "BS RBAC");
        User admin = createUser("t17.rbac.admin@clinic.local", "Admin RBAC", Role.ADMIN);

        LocalDate day35 = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(35);
        TimeSlot farSlot = createSingleSlot(doctor, day35, LocalTime.of(9, 0), LocalTime.of(9, 30), 1);

        String patientToken = jwtService.generateAccessToken(patient.getUser());
        String doctorToken = jwtService.generateAccessToken(doctor.getUser());
        String adminToken = jwtService.generateAccessToken(admin);

        String body = """
                {"doctorId": %d, "timeSlotId": %d}
                """.formatted(doctor.getId(), farSlot.getId());

        // PATIENT > 30 days -> 400
        mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("BOOKING_TOO_FAR_IN_ADVANCE"));

        // DOCTOR -> 403
        mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        // ADMIN -> 403
        mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        // Unauthenticated -> 401
        mockMvc.perform(post("/api/v1/appointments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("TC-08 (FR-BOK-01 AC-1, BR-09): 5 concurrent patients race for 1 slot -> exactly 1 gets 201, 4 get 409, no double-booking")
    void tc08_concurrentDoubleBookingPrevention() throws Exception {
        Doctor doctor = createActiveDoctor("t17.tc08.doc@clinic.local", "BS Concurrency");
        LocalDate targetDate = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(3);
        TimeSlot contestedSlot = createSingleSlot(doctor, targetDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 1);

        int threadCount = 5;
        List<String> patientTokens = new ArrayList<>();
        for (int i = 1; i <= threadCount; i++) {
            Patient p = createPatientWithUser("t17.tc08.p" + i + "@clinic.local", "Bệnh nhân Race " + i);
            patientTokens.add(jwtService.generateAccessToken(p.getUser()));
        }

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        String payload = """
                {
                  "doctorId": %d,
                  "timeSlotId": %d,
                  "symptoms": "Đặt lịch đồng thời kiểm thử TC-08"
                }
                """.formatted(doctor.getId(), contestedSlot.getId());

        for (int i = 0; i < threadCount; i++) {
            final String token = patientTokens.get(i);
            Callable<Integer> task = () -> {
                readyLatch.countDown();
                startLatch.await(10, TimeUnit.SECONDS);
                MvcResult mvcResult = mockMvc.perform(post("/api/v1/appointments")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                        .andReturn();
                return mvcResult.getResponse().getStatus();
            };
            futures.add(executor.submit(task));
        }

        assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> future : futures) {
            statuses.add(future.get(15, TimeUnit.SECONDS));
        }
        executor.shutdownNow();

        long createdCount = statuses.stream().filter(s -> s == 201).count();
        long conflictCount = statuses.stream().filter(s -> s == 409).count();

        assertThat(createdCount).isEqualTo(1L);
        assertThat(conflictCount).isEqualTo(threadCount - 1L);

        TimeSlot finalSlot = timeSlotRepository.findById(contestedSlot.getId()).orElseThrow();
        assertThat(finalSlot.getBookedCount()).isEqualTo(1);
        assertThat(finalSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);

        List<Appointment> persistedAppointments = appointmentRepository.findByTimeSlotIdsAndStatuses(
                List.of(contestedSlot.getId()),
                List.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED, AppointmentStatus.CHECKED_IN)
        );
        assertThat(persistedAppointments).hasSize(1);
    }

    private void bookAndTrack(String token, Long doctorId, Long timeSlotId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorId": %d, "timeSlotId": %d}
                                """.formatted(doctorId, timeSlotId)))
                .andExpect(status().isCreated())
                .andReturn();
        createdAppointmentIds.add(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong());
    }

    private User createUser(String email, String fullName, Role role) {
        User user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName(fullName)
                .phone("090" + String.format("%07d", Math.abs(email.hashCode()) % 10_000_000))
                .role(role)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(0)
                .build();
        User saved = userRepository.save(user);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private Patient createPatientWithUser(String email, String fullName) {
        User user = createUser(email, fullName, Role.PATIENT);
        Patient patient = Patient.builder()
                .user(user)
                .patientCode("PAT-T17-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .fullName(fullName)
                .phone(user.getPhone())
                .dateOfBirth(LocalDate.of(1995, 5, 15))
                .build();
        Patient saved = patientRepository.save(patient);
        createdPatientIds.add(saved.getId());
        return saved;
    }

    private Patient createWalkInPatient(String fullName) {
        Patient patient = Patient.builder()
                .user(null)
                .patientCode("PAT-WI-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .fullName(fullName)
                .phone("0912345678")
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .build();
        Patient saved = patientRepository.save(patient);
        createdPatientIds.add(saved.getId());
        return saved;
    }

    private Doctor createActiveDoctor(String email, String fullName) {
        User user = createUser(email, fullName, Role.DOCTOR);
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();
        Doctor doctor = Doctor.builder()
                .user(user)
                .specialty(specialty)
                .title("ThS.BS")
                .licenseNumber("LIC-T17-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .yearsOfExperience(8)
                .consultationFee(new BigDecimal("250000"))
                .roomNumber("P201")
                .status(DoctorStatus.ACTIVE)
                .build();
        Doctor saved = doctorRepository.save(doctor);
        createdDoctorIds.add(saved.getId());
        return saved;
    }

    private TimeSlot createSingleSlot(Doctor doctor, LocalDate date, LocalTime start, LocalTime end, int maxPatients) {
        DoctorSchedule schedule = DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(date)
                .startTime(start)
                .endTime(end)
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(maxPatients)
                .build();
        DoctorSchedule savedSchedule = doctorScheduleRepository.save(schedule);
        createdScheduleIds.add(savedSchedule.getId());

        TimeSlot slot = TimeSlot.builder()
                .schedule(savedSchedule)
                .doctor(doctor)
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .maxPatients(maxPatients)
                .bookedCount(0)
                .status(TimeSlotStatus.AVAILABLE)
                .version(0L)
                .build();
        TimeSlot savedSlot = timeSlotRepository.save(slot);
        createdSlotIds.add(savedSlot.getId());
        return savedSlot;
    }
}
