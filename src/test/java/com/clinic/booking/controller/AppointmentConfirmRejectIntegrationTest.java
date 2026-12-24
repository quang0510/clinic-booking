package com.clinic.booking.controller;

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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T20 (F08): Integration Tests cho PATCH /api/v1/appointments/{id}/confirm
 * và PATCH /api/v1/appointments/{id}/reject (FR-APT-01, BR-14).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AppointmentConfirmRejectIntegrationTest {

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
        for (Long id : createdAppointmentIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE appointment_id = ?", id);
            jdbcTemplate.update("DELETE FROM appointments WHERE id = ?", id);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", userId);
        }
        for (Long id : createdSlotIds) {
            jdbcTemplate.update("DELETE FROM time_slots WHERE id = ?", id);
        }
        for (Long id : createdScheduleIds) {
            jdbcTemplate.update("DELETE FROM doctor_schedules WHERE id = ?", id);
        }
        for (Long id : createdDoctorIds) {
            jdbcTemplate.update("DELETE FROM doctors WHERE id = ?", id);
        }
        for (Long id : createdPatientIds) {
            jdbcTemplate.update("DELETE FROM patients WHERE id = ?", id);
        }
        for (Long id : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", id);
        }
        createdAppointmentIds.clear();
        createdSlotIds.clear();
        createdScheduleIds.clear();
        createdDoctorIds.clear();
        createdPatientIds.clear();
        createdUserIds.clear();
    }

    @Test
    @DisplayName("FR-APT-01 AC-1: Lễ tân & Admin xác nhận lịch PENDING -> 200 OK, CONFIRMED, ghi confirmedBy/confirmedAt và tạo In-app notification")
    void confirmPendingAppointmentByReceptionistAndAdmin() throws Exception {
        User receptionist = createUser(Role.RECEPTIONIST);
        User admin = createUser(Role.ADMIN);
        Patient patient = createPatientWithUser();
        Doctor doctor = createDoctor();
        LocalDate futureDate = LocalDate.now().plusDays(3);

        TimeSlot slot1 = createSlot(doctor, futureDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment apt1 = createAppointment(patient, doctor, slot1, AppointmentStatus.PENDING);

        mockMvc.perform(patch("/api/v1/appointments/{id}/confirm", apt1.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(receptionist)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedBy").value(receptionist.getId()))
                .andExpect(jsonPath("$.confirmedAt").isNotEmpty());

        Appointment reloaded1 = appointmentRepository.findById(apt1.getId()).orElseThrow();
        assertThat(reloaded1.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(reloaded1.getConfirmedBy().getId()).isEqualTo(receptionist.getId());
        assertThat(reloaded1.getConfirmedAt()).isNotNull();

        List<Notification> notifications = notificationRepository.findAll().stream()
                .filter(n -> n.getAppointment() != null && n.getAppointment().getId().equals(apt1.getId()))
                .toList();
        assertThat(notifications)
                .anyMatch(n -> AppointmentNotificationService.TYPE_APPOINTMENT_CONFIRMED.equals(n.getType())
                        && n.getUser().getId().equals(patient.getUser().getId()));

        // Admin cũng xác nhận được lịch PENDING
        TimeSlot slot2 = createSlot(doctor, futureDate, LocalTime.of(10, 0), LocalTime.of(10, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment apt2 = createAppointment(patient, doctor, slot2, AppointmentStatus.PENDING);

        mockMvc.perform(patch("/api/v1/appointments/{id}/confirm", apt2.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedBy").value(admin.getId()));
    }

    @Test
    @DisplayName("FR-APT-01 AC-2: Từ chối thiếu lý do -> 400 Bad Request; nhập đủ lý do -> 200 OK, REJECTED, giải phóng slot FULL -> AVAILABLE")
    void rejectPendingAppointmentValidatesReasonAndReleasesSlot() throws Exception {
        User receptionist = createUser(Role.RECEPTIONIST);
        Patient patient = createPatientWithUser();
        Doctor doctor = createDoctor();
        LocalDate futureDate = LocalDate.now().plusDays(4);

        TimeSlot slot = createSlot(doctor, futureDate, LocalTime.of(14, 0), LocalTime.of(14, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment apt = createAppointment(patient, doctor, slot, AppointmentStatus.PENDING);

        // Lý do trống -> 400
        mockMvc.perform(patch("/api/v1/appointments/{id}/reject", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(receptionist))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rejectReason", "   "))))
                .andExpect(status().isBadRequest());

        // Lý do quá ngắn (< 5 ký tự) -> 400
        mockMvc.perform(patch("/api/v1/appointments/{id}/reject", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(receptionist))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rejectReason", "abc"))))
                .andExpect(status().isBadRequest());

        // Lý do hợp lệ -> 200 OK
        String validReason = "Chuyên khoa không phù hợp, đề nghị đặt sang Nội tổng quát";
        mockMvc.perform(patch("/api/v1/appointments/{id}/reject", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(receptionist))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rejectReason", validReason))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value(validReason));

        Appointment reloadedApt = appointmentRepository.findById(apt.getId()).orElseThrow();
        TimeSlot reloadedSlot = timeSlotRepository.findById(slot.getId()).orElseThrow();
        assertThat(reloadedApt.getStatus()).isEqualTo(AppointmentStatus.REJECTED);
        assertThat(reloadedApt.getRejectReason()).isEqualTo(validReason);
        assertThat(reloadedSlot.getBookedCount()).isEqualTo(0);
        assertThat(reloadedSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);

        List<Notification> notifications = notificationRepository.findAll().stream()
                .filter(n -> n.getAppointment() != null && n.getAppointment().getId().equals(apt.getId()))
                .toList();
        assertThat(notifications)
                .anyMatch(n -> AppointmentNotificationService.TYPE_APPOINTMENT_REJECTED.equals(n.getType())
                        && n.getMessage().contains(validReason));
    }

    @Test
    @DisplayName("FR-APT-01 E1: Bệnh nhân vừa tự hủy lịch trước khi Lễ tân xác nhận -> 409 Conflict (APPOINTMENT_STATUS_CONFLICT)")
    void confirmAfterPatientCancelledReturns409Conflict() throws Exception {
        User receptionist = createUser(Role.RECEPTIONIST);
        Patient patient = createPatientWithUser();
        Doctor doctor = createDoctor();
        LocalDate futureDate = LocalDate.now().plusDays(5);

        TimeSlot slot = createSlot(doctor, futureDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment apt = createAppointment(patient, doctor, slot, AppointmentStatus.PENDING);

        // Bệnh nhân tự hủy trước
        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(patient.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "Bận việc đột xuất nên hủy"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // Lễ tân nhấn xác nhận ngay sau đó -> 409 Conflict
        mockMvc.perform(patch("/api/v1/appointments/{id}/confirm", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(receptionist)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("APPOINTMENT_STATUS_CONFLICT"));

        // Lễ tân nhấn từ chối cũng nhận 409 Conflict
        mockMvc.perform(patch("/api/v1/appointments/{id}/reject", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(receptionist))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rejectReason", "Không phù hợp chuyên khoa"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("APPOINTMENT_STATUS_CONFLICT"));
    }

    @Test
    @DisplayName("RBAC: PATIENT và DOCTOR gọi /confirm hoặc /reject đều bị chặn 403 Forbidden")
    void patientAndDoctorForbiddenFromConfirmAndReject() throws Exception {
        Patient patient = createPatientWithUser();
        Doctor doctor = createDoctor();
        LocalDate futureDate = LocalDate.now().plusDays(6);
        TimeSlot slot = createSlot(doctor, futureDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment apt = createAppointment(patient, doctor, slot, AppointmentStatus.PENDING);

        String rejectPayload = objectMapper.writeValueAsString(Map.of("rejectReason", "Lý do hợp lệ đủ dài"));

        mockMvc.perform(patch("/api/v1/appointments/{id}/confirm", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(patient.getUser())))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/appointments/{id}/reject", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(patient.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectPayload))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/appointments/{id}/confirm", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(doctor.getUser())))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/appointments/{id}/reject", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(doctor.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectPayload))
                .andExpect(status().isForbidden());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateAccessToken(user);
    }

    private User createUser(Role role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .email("t20-" + role.name().toLowerCase() + "-" + suffix + "@clinic.local")
                .passwordHash(passwordEncoder.encode("Password@123"))
                .fullName("User T20 " + role.name())
                .phone("09" + Math.abs(suffix.hashCode() % 100_000_000))
                .role(role)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    private Patient createPatientWithUser() {
        User user = createUser(Role.PATIENT);
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Patient patient = patientRepository.save(Patient.builder()
                .user(user)
                .patientCode("PAT-T20-" + suffix)
                .fullName(user.getFullName())
                .phone("0912345678")
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Doctor createDoctor() {
        User user = createUser(Role.DOCTOR);
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Doctor doctor = doctorRepository.save(Doctor.builder()
                .user(user)
                .specialty(specialty)
                .licenseNumber("CCHN-T20-" + suffix)
                .title("BS.CKI")
                .roomNumber("P.201")
                .consultationFee(new BigDecimal("300000"))
                .status(DoctorStatus.ACTIVE)
                .build());
        createdDoctorIds.add(doctor.getId());
        return doctor;
    }

    private TimeSlot createSlot(
            Doctor doctor,
            LocalDate date,
            LocalTime start,
            LocalTime end,
            int maxPatients,
            int bookedCount,
            TimeSlotStatus status
    ) {
        DoctorSchedule schedule = doctorScheduleRepository.save(DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(date)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(maxPatients)
                .build());
        createdScheduleIds.add(schedule.getId());

        TimeSlot slot = timeSlotRepository.save(TimeSlot.builder()
                .doctor(doctor)
                .schedule(schedule)
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .maxPatients(maxPatients)
                .bookedCount(bookedCount)
                .status(status)
                .build());
        createdSlotIds.add(slot.getId());
        return slot;
    }

    private Appointment createAppointment(
            Patient patient,
            Doctor doctor,
            TimeSlot slot,
            AppointmentStatus status
    ) {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Appointment appointment = appointmentRepository.save(Appointment.builder()
                .appointmentCode("APT-T20-" + suffix)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Khám kiểm tra tổng quát")
                .rescheduleCount(0)
                .requiresReschedule(Boolean.FALSE)
                .build());
        createdAppointmentIds.add(appointment.getId());
        return appointment;
    }
}
