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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T19 (F07): Integration & Concurrency Tests cho PATCH /api/v1/appointments/{id}/reschedule
 * (FR-BOK-04, BR-08, BR-09, BR-10, BR-12, TC-10).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AppointmentRescheduleIntegrationTest {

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
        for (Long patientId : createdPatientIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE appointment_id IN (SELECT id FROM appointments WHERE patient_id = ?)", patientId);
            jdbcTemplate.update("DELETE FROM appointments WHERE patient_id = ?", patientId);
        }
        for (Long apptId : createdAppointmentIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE appointment_id = ?", apptId);
            jdbcTemplate.update("DELETE FROM appointments WHERE id = ?", apptId);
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
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdAppointmentIds.clear();
        createdSlotIds.clear();
        createdScheduleIds.clear();
        createdDoctorIds.clear();
        createdPatientIds.clear();
        createdUserIds.clear();
    }

    private User createUser(String prefix, Role role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .email(prefix + "-" + suffix + "@clinic.local")
                .passwordHash(passwordEncoder.encode("Clinic@12345"))
                .fullName("User " + prefix + " " + suffix)
                .phone("09" + Math.abs(suffix.hashCode() % 100000000))
                .role(role)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    private Patient createPatient(User user) {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Patient patient = patientRepository.save(Patient.builder()
                .user(user)
                .patientCode("PAT-T19-" + suffix)
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Doctor createDoctor(String prefix, Specialty specialty) {
        User doctorUser = createUser(prefix, Role.DOCTOR);
        Doctor doctor = doctorRepository.save(Doctor.builder()
                .user(doctorUser)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("LIC-T19-" + UUID.randomUUID().toString().substring(0, 8))
                .roomNumber("P.301")
                .consultationFee(new BigDecimal("300000"))
                .status(DoctorStatus.ACTIVE)
                .build());
        createdDoctorIds.add(doctor.getId());
        return doctor;
    }

    private TimeSlot createSlot(Doctor doctor, LocalDate date, LocalTime start, LocalTime end, TimeSlotStatus status, int bookedCount) {
        DoctorSchedule schedule = doctorScheduleRepository.save(DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(date)
                .startTime(start)
                .endTime(end)
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(1)
                .build());
        createdScheduleIds.add(schedule.getId());

        TimeSlot slot = timeSlotRepository.save(TimeSlot.builder()
                .doctor(doctor)
                .schedule(schedule)
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .maxPatients(1)
                .bookedCount(bookedCount)
                .status(status)
                .build());
        createdSlotIds.add(slot.getId());
        return slot;
    }

    private Appointment createAppointment(Patient patient, Doctor doctor, TimeSlot slot, AppointmentStatus status, int rescheduleCount, boolean requiresReschedule) {
        String code = "APT-T19-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Appointment appt = appointmentRepository.save(Appointment.builder()
                .appointmentCode(code)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Triệu chứng test T19")
                .rescheduleCount(rescheduleCount)
                .requiresReschedule(requiresReschedule)
                .build());
        createdAppointmentIds.add(appt.getId());
        return appt;
    }

    @Test
    @DisplayName("FR-BOK-04 AC-1 & BR-12: Đổi lịch lần 1 (cùng BS -> giữ CONFIRMED), lần 2 (khác BS cùng chuyên khoa -> PENDING), lần 3 bị chặn (400)")
    void rescheduleAppointment_sameDoctorDifferentDoctorAndLimitEnforcement() throws Exception {
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();

        User patientUser = createUser("pat-res-flow", Role.PATIENT);
        Patient patient = createPatient(patientUser);
        Doctor doctorA = createDoctor("doc-res-a", specialty);
        Doctor doctorB = createDoctor("doc-res-b", specialty);

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        LocalDate dayAfter = tomorrow.plusDays(1);
        TimeSlot slot1 = createSlot(doctorA, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot slot2 = createSlot(doctorA, tomorrow, LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.AVAILABLE, 0);
        TimeSlot slot3 = createSlot(doctorB, dayAfter, LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.AVAILABLE, 0);
        TimeSlot slot4 = createSlot(doctorB, dayAfter, LocalTime.of(15, 0), LocalTime.of(15, 30), TimeSlotStatus.AVAILABLE, 0);

        Appointment appt = createAppointment(patient, doctorA, slot1, AppointmentStatus.CONFIRMED, 0, false);
        String token = jwtService.generateAccessToken(patientUser);

        // Lần 1: Đổi sang slot2 của cùng BS A -> giữ CONFIRMED, rescheduleCount = 1
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", appt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newTimeSlotId", slot2.getId(),
                                "reason", "Đổi sang buổi chiều"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.timeSlotId").value(slot2.getId()))
                .andExpect(jsonPath("$.doctorId").value(doctorA.getId()))
                .andExpect(jsonPath("$.rescheduleCount").value(1))
                .andExpect(jsonPath("$.canReschedule").value(true));

        assertThat(timeSlotRepository.findById(slot1.getId()).orElseThrow().getBookedCount()).isZero();
        assertThat(timeSlotRepository.findById(slot1.getId()).orElseThrow().getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
        assertThat(timeSlotRepository.findById(slot2.getId()).orElseThrow().getBookedCount()).isEqualTo(1);
        assertThat(timeSlotRepository.findById(slot2.getId()).orElseThrow().getStatus()).isEqualTo(TimeSlotStatus.FULL);

        // Lần 2: Đổi sang slot3 của BS B (cùng chuyên khoa) -> về PENDING, rescheduleCount = 2, canReschedule = false
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", appt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newTimeSlotId", slot3.getId(),
                                "reason", "Đổi sang bác sĩ B ngày hôm sau"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.timeSlotId").value(slot3.getId()))
                .andExpect(jsonPath("$.doctorId").value(doctorB.getId()))
                .andExpect(jsonPath("$.rescheduleCount").value(2))
                .andExpect(jsonPath("$.canReschedule").value(false));

        assertThat(timeSlotRepository.findById(slot2.getId()).orElseThrow().getBookedCount()).isZero();
        assertThat(timeSlotRepository.findById(slot2.getId()).orElseThrow().getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
        assertThat(timeSlotRepository.findById(slot3.getId()).orElseThrow().getBookedCount()).isEqualTo(1);
        assertThat(timeSlotRepository.findById(slot3.getId()).orElseThrow().getStatus()).isEqualTo(TimeSlotStatus.FULL);

        // Lần 3: Đã chạm trần 2 lần -> 400 RESCHEDULE_LIMIT_EXCEEDED
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", appt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newTimeSlotId", slot4.getId()
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("RESCHEDULE_LIMIT_EXCEEDED"));

        // Kiểm tra có thông báo APPOINTMENT_RESCHEDULED cho bệnh nhân và bác sĩ A
        List<Notification> patientNotis = notificationRepository.findByUserIdOrderByCreatedAtDesc(patientUser.getId());
        assertThat(patientNotis)
                .anyMatch(n -> AppointmentNotificationService.TYPE_APPOINTMENT_RESCHEDULED.equals(n.getType()));
        List<Notification> doctorANotis = notificationRepository.findByUserIdOrderByCreatedAtDesc(doctorA.getUser().getId());
        assertThat(doctorANotis)
                .anyMatch(n -> AppointmentNotificationService.TYPE_APPOINTMENT_RESCHEDULED.equals(n.getType()));
    }

    @Test
    @DisplayName("FR-BOK-04 E3 & A1: Chặn bệnh nhân đổi lịch < 4h, nhưng cho phép miễn trừ khi requires_reschedule = true")
    void rescheduleAppointment_under4HoursAndEmergencyLeaveExemption() throws Exception {
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();

        User patientUser = createUser("pat-res-4h", Role.PATIENT);
        Patient patient = createPatient(patientUser);
        Doctor doctor = createDoctor("doc-res-4h", specialty);

        LocalDateTime inTwoHours = LocalDateTime.now(TimeConfig.CLINIC_ZONE).plusHours(2).withSecond(0).withNano(0);
        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        TimeSlot nearSlot = createSlot(doctor, inTwoHours.toLocalDate(), inTwoHours.toLocalTime(),
                inTwoHours.toLocalTime().plusMinutes(30), TimeSlotStatus.FULL, 1);
        TimeSlot targetSlot = createSlot(doctor, tomorrow, LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.AVAILABLE, 0);

        Appointment appt = createAppointment(patient, doctor, nearSlot, AppointmentStatus.CONFIRMED, 0, false);
        String token = jwtService.generateAccessToken(patientUser);

        // Chưa được miễn trừ -> bị chặn 400 RESCHEDULE_DEADLINE_EXCEEDED
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", appt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newTimeSlotId", targetSlot.getId()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("RESCHEDULE_DEADLINE_EXCEEDED"));

        // Giả lập bác sĩ nghỉ đột xuất (BR-13): slot cũ BLOCKED, requires_reschedule = true, reschedule_count = 2
        nearSlot.setStatus(TimeSlotStatus.BLOCKED);
        timeSlotRepository.saveAndFlush(nearSlot);
        appt.setRequiresReschedule(Boolean.TRUE);
        appt.setRescheduleCount(2);
        appointmentRepository.saveAndFlush(appt);

        // Được miễn trừ giới hạn 4h & 2 lần, không tăng reschedule_count
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", appt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newTimeSlotId", targetSlot.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeSlotId").value(targetSlot.getId()))
                .andExpect(jsonPath("$.rescheduleCount").value(2))
                .andExpect(jsonPath("$.requiresReschedule").value(false));

        // Slot cũ giảm booked_count về 0 nhưng vẫn giữ BLOCKED
        TimeSlot refreshedOld = timeSlotRepository.findById(nearSlot.getId()).orElseThrow();
        assertThat(refreshedOld.getBookedCount()).isZero();
        assertThat(refreshedOld.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
    }

    @Test
    @DisplayName("TC-10 (FR-BOK-04 AC-2): Đổi lịch sang slot mới đã đầy hoặc xung đột đồng thời -> 409 Conflict và giữ nguyên slot cũ")
    void rescheduleAppointment_tc10_fullTargetAndConcurrentRace_preservesOldSlot() throws Exception {
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();

        User userA = createUser("pat-tc10-a", Role.PATIENT);
        Patient patientA = createPatient(userA);
        User userB = createUser("pat-tc10-b", Role.PATIENT);
        Patient patientB = createPatient(userB);
        Doctor doctor = createDoctor("doc-tc10", specialty);

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        TimeSlot slotA = createSlot(doctor, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), TimeSlotStatus.FULL, 1);
        TimeSlot alreadyFullSlot = createSlot(doctor, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot raceTargetSlot = createSlot(doctor, tomorrow, LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.AVAILABLE, 0);

        Appointment apptA = createAppointment(patientA, doctor, slotA, AppointmentStatus.CONFIRMED, 0, false);
        String tokenA = jwtService.generateAccessToken(userA);
        String tokenB = jwtService.generateAccessToken(userB);

        // Trường hợp 1: Đổi sang slot đã FULL -> 409 SLOT_ALREADY_FULL, slotA cũ không bị giải phóng
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", apptA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newTimeSlotId", alreadyFullSlot.getId()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SLOT_ALREADY_FULL"));

        TimeSlot slotAAfterFail = timeSlotRepository.findById(slotA.getId()).orElseThrow();
        Appointment apptAAfterFail = appointmentRepository.findById(apptA.getId()).orElseThrow();
        assertThat(slotAAfterFail.getBookedCount()).isEqualTo(1);
        assertThat(slotAAfterFail.getStatus()).isEqualTo(TimeSlotStatus.FULL);
        assertThat(apptAAfterFail.getTimeSlot().getId()).isEqualTo(slotA.getId());
        assertThat(apptAAfterFail.getRescheduleCount()).isZero();

        // Trường hợp 2: Đua đồng thời — Patient A đổi sang raceTargetSlot cùng lúc Patient B đặt raceTargetSlot
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Integer> rescheduleFuture = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                MvcResult res = mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", apptA.getId())
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of("newTimeSlotId", raceTargetSlot.getId()))))
                        .andReturn();
                return res.getResponse().getStatus();
            });

            Future<Integer> bookingFuture = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                MvcResult res = mockMvc.perform(post("/api/v1/appointments")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "doctorId", doctor.getId(),
                                        "timeSlotId", raceTargetSlot.getId(),
                                        "symptoms", "Khám tim mạch"
                                ))))
                        .andReturn();
                return res.getResponse().getStatus();
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int rescheduleStatus = rescheduleFuture.get(15, TimeUnit.SECONDS);
            int bookingStatus = bookingFuture.get(15, TimeUnit.SECONDS);

            // Đúng 1 luồng thành công (200 hoặc 201) và đúng 1 luồng bị 409 Conflict
            boolean rescheduleWon = (rescheduleStatus == 200 && bookingStatus == 409);
            boolean bookingWon = (rescheduleStatus == 409 && bookingStatus == 201);
            assertThat(rescheduleWon || bookingWon)
                    .as("Expected one winner and one 409 conflict, got reschedule=%d, booking=%d", rescheduleStatus, bookingStatus)
                    .isTrue();

            TimeSlot finalTarget = timeSlotRepository.findById(raceTargetSlot.getId()).orElseThrow();
            assertThat(finalTarget.getBookedCount()).isEqualTo(1);
            assertThat(finalTarget.getStatus()).isEqualTo(TimeSlotStatus.FULL);

            TimeSlot finalSlotA = timeSlotRepository.findById(slotA.getId()).orElseThrow();
            Appointment finalApptA = appointmentRepository.findById(apptA.getId()).orElseThrow();
            if (bookingWon) {
                // Rollback hoàn toàn: slotA vẫn giữ nguyên 1 chỗ và rescheduleCount = 0
                assertThat(finalSlotA.getBookedCount()).isEqualTo(1);
                assertThat(finalSlotA.getStatus()).isEqualTo(TimeSlotStatus.FULL);
                assertThat(finalApptA.getTimeSlot().getId()).isEqualTo(slotA.getId());
                assertThat(finalApptA.getRescheduleCount()).isZero();
            } else {
                // Đổi lịch thắng: slotA giải phóng về 0 (AVAILABLE), apptA trỏ sang raceTargetSlot
                assertThat(finalSlotA.getBookedCount()).isZero();
                assertThat(finalSlotA.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
                assertThat(finalApptA.getTimeSlot().getId()).isEqualTo(raceTargetSlot.getId());
                assertThat(finalApptA.getRescheduleCount()).isEqualTo(1);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("FR-BOK-04 RBAC, IDOR & Validation: DOCTOR -> 403, Patient khác -> 403, thiếu newTimeSlotId -> 400")
    void rescheduleAppointment_rbacIdorAndValidation() throws Exception {
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();

        User userA = createUser("pat-res-rbac-a", Role.PATIENT);
        Patient patientA = createPatient(userA);
        User userB = createUser("pat-res-rbac-b", Role.PATIENT);
        createPatient(userB);
        Doctor doctor = createDoctor("doc-res-rbac", specialty);

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        TimeSlot slot1 = createSlot(doctor, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        TimeSlot slot2 = createSlot(doctor, tomorrow, LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.AVAILABLE, 0);
        Appointment apptA = createAppointment(patientA, doctor, slot1, AppointmentStatus.CONFIRMED, 0, false);

        String tokenA = jwtService.generateAccessToken(userA);
        String tokenB = jwtService.generateAccessToken(userB);
        String tokenDoc = jwtService.generateAccessToken(doctor.getUser());

        // Validation: thiếu newTimeSlotId -> 400
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", apptA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        // RBAC: DOCTOR không có quyền đổi lịch -> 403
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", apptA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenDoc)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newTimeSlotId", slot2.getId()))))
                .andExpect(status().isForbidden());

        // Chống IDOR: Patient B không được đổi lịch của Patient A -> 403 ACCESS_DENIED
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", apptA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newTimeSlotId", slot2.getId()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }
}
