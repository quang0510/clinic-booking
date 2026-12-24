package com.clinic.booking.controller;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.MedicalRecord;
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
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.NotificationRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
import com.clinic.booking.service.AppointmentNotificationService;
import com.clinic.booking.service.AppointmentService;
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
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T21 (F08): Integration Tests cho PATCH /api/v1/appointments/{id}/check-in,
 * /complete, /no-show và tác vụ tự động đánh dấu NO_SHOW (FR-APT-02..03, BR-14..16).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AppointmentLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clinicClock;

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
    private MedicalRecordRepository medicalRecordRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private AppointmentService appointmentService;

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
        for (Long id : createdAppointmentIds) {
            jdbcTemplate.update("DELETE FROM prescriptions WHERE medical_record_id IN (SELECT id FROM medical_records WHERE appointment_id = ?)", id);
            jdbcTemplate.update("DELETE FROM medical_records WHERE appointment_id = ?", id);
            jdbcTemplate.update("DELETE FROM notifications WHERE appointment_id = ?", id);
            jdbcTemplate.update("DELETE FROM appointments WHERE id = ?", id);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", userId);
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
    @DisplayName("Check-in liên tiếp 2 bệnh nhân cùng ca -> cấp queueNumber 1 và 2, gửi thông báo cho Bác sĩ; lịch ngày mai trả 400")
    void checkIn_allocatesSequentialQueueNumbersAndRejectsTomorrow() throws Exception {
        User rcUser = createUser(Role.RECEPTIONIST, "Lễ Tân Checkin");
        Doctor doctor = createDoctor();
        Patient patient1 = createPatient("Bệnh Nhân 1");
        Patient patient2 = createPatient("Bệnh Nhân 2");

        LocalDateTime now = LocalDateTime.now(clinicClock).truncatedTo(ChronoUnit.MINUTES);
        LocalDate today = now.toLocalDate();
        LocalTime slotStart = now.getHour() < 23
                ? now.toLocalTime().plusMinutes(10)
                : now.toLocalTime().minusMinutes(5);
        LocalTime slotEnd = slotStart.plusMinutes(20);
        LocalTime slot2Start = slotStart.plusMinutes(20);
        LocalTime slot2End = slot2Start.plusMinutes(20);
        if (slot2End.isBefore(slotStart)) {
            slot2Start = slotStart.minusMinutes(10);
            slot2End = slotStart;
        }

        DoctorSchedule todaySchedule = createSchedule(doctor, today, LocalTime.of(0, 0), LocalTime.of(23, 59));
        TimeSlot slot1 = createSlot(doctor, todaySchedule, today, slotStart, slotEnd);
        TimeSlot slot2 = createSlot(doctor, todaySchedule, today, slot2Start, slot2End);

        Appointment apt1 = createAppointment(patient1, doctor, slot1, AppointmentStatus.CONFIRMED);
        Appointment apt2 = createAppointment(patient2, doctor, slot2, AppointmentStatus.CONFIRMED);

        String rcToken = jwtService.generateAccessToken(rcUser);

        mockMvc.perform(patch("/api/v1/appointments/{id}/check-in", apt1.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rcToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.queueNumber").value(1))
                .andExpect(jsonPath("$.checkedInAt").isNotEmpty())
                .andExpect(jsonPath("$.roomNumber").value(doctor.getRoomNumber()));

        mockMvc.perform(patch("/api/v1/appointments/{id}/check-in", apt2.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rcToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("note", "Bệnh nhân mang đủ giấy tờ"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.queueNumber").value(2));

        List<Notification> doctorNotices = notificationRepository.findAll().stream()
                .filter(n -> n.getUser().getId().equals(doctor.getUser().getId())
                        && AppointmentNotificationService.TYPE_APPOINTMENT_CHECKED_IN.equals(n.getType()))
                .toList();
        assertThat(doctorNotices).hasSize(2);

        // AC-2: Lịch ngày mai bị từ chối 400 CHECK_IN_WRONG_DATE
        LocalDate tomorrow = today.plusDays(1);
        DoctorSchedule tomorrowSchedule = createSchedule(doctor, tomorrow, LocalTime.of(8, 0), LocalTime.of(12, 0));
        TimeSlot tomorrowSlot = createSlot(doctor, tomorrowSchedule, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30));
        Appointment tomorrowApt = createAppointment(patient1, doctor, tomorrowSlot, AppointmentStatus.CONFIRMED);

        mockMvc.perform(patch("/api/v1/appointments/{id}/check-in", tomorrowApt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rcToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CHECK_IN_WRONG_DATE"));
    }

    @Test
    @DisplayName("Complete buổi khám: chưa có EMR trả 400 MEDICAL_RECORD_REQUIRED, có EMR trả 200 COMPLETED; bác sĩ khác trả 403")
    void completeAppointment_requiresMedicalRecordAndAssignedDoctor() throws Exception {
        Doctor assignedDoctor = createDoctor();
        Doctor otherDoctor = createDoctor();
        Patient patient = createPatient("Bệnh Nhân Hoàn Thành");
        LocalDate today = LocalDate.now(clinicClock);

        DoctorSchedule schedule = createSchedule(assignedDoctor, today, LocalTime.of(8, 0), LocalTime.of(12, 0));
        TimeSlot slot = createSlot(assignedDoctor, schedule, today, LocalTime.of(9, 0), LocalTime.of(9, 30));
        Appointment appointment = createAppointment(patient, assignedDoctor, slot, AppointmentStatus.CHECKED_IN);

        String doctorToken = jwtService.generateAccessToken(assignedDoctor.getUser());
        String otherDoctorToken = jwtService.generateAccessToken(otherDoctor.getUser());

        // Chống IDOR: bác sĩ khác -> 403
        mockMvc.perform(patch("/api/v1/appointments/{id}/complete", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherDoctorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // FR-APT-03 E1: chưa có hồ sơ bệnh án -> 400
        mockMvc.perform(patch("/api/v1/appointments/{id}/complete", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MEDICAL_RECORD_REQUIRED"));

        // Lưu hồ sơ bệnh án có chẩn đoán
        medicalRecordRepository.saveAndFlush(MedicalRecord.builder()
                .appointment(appointment)
                .patient(patient)
                .doctor(assignedDoctor)
                .visitDate(today)
                .chiefComplaint("Đau đầu nhẹ 2 ngày")
                .diagnosis("Đau đầu căng thẳng")
                .build());

        // AC-1: Hoàn thành buổi khám -> 200 COMPLETED
        mockMvc.perform(patch("/api/v1/appointments/{id}/complete", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("note", "Đã kê đơn và dặn tái khám"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());

        Appointment reloaded = appointmentRepository.findById(appointment.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(AppointmentStatus.COMPLETED);
        assertThat(reloaded.getCompletedAt()).isNotNull();

        List<Notification> patientNotices = notificationRepository.findAll().stream()
                .filter(n -> n.getAppointment() != null
                        && n.getAppointment().getId().equals(appointment.getId())
                        && AppointmentNotificationService.TYPE_APPOINTMENT_COMPLETED.equals(n.getType()))
                .toList();
        assertThat(patientNotices).hasSize(1);
    }

    @Test
    @DisplayName("No-show thủ công (quá 15p -> 200, chưa quá 15p -> 400) & tự động (quá 30p -> NO_SHOW)")
    void noShow_manualAndAutomatic() throws Exception {
        User rcUser = createUser(Role.RECEPTIONIST, "Lễ Tân NoShow");
        Doctor doctor = createDoctor();
        Patient patient = createPatient("Bệnh Nhân Vắng Mặt");
        LocalDate today = LocalDate.now(clinicClock);

        // Lịch ngày hôm qua -> chắc chắn quá 15p và quá 30p
        LocalDate yesterday = today.minusDays(1);
        DoctorSchedule pastSchedule = createSchedule(doctor, yesterday, LocalTime.of(8, 0), LocalTime.of(12, 0));
        TimeSlot pastSlot1 = createSlot(doctor, pastSchedule, yesterday, LocalTime.of(9, 0), LocalTime.of(9, 30));
        TimeSlot pastSlot2 = createSlot(doctor, pastSchedule, yesterday, LocalTime.of(9, 30), LocalTime.of(10, 0));
        Appointment manualNoShowApt = createAppointment(patient, doctor, pastSlot1, AppointmentStatus.CONFIRMED);
        Appointment autoNoShowApt = createAppointment(patient, doctor, pastSlot2, AppointmentStatus.CONFIRMED);

        // Lịch ngày mai -> chắc chắn chưa quá 15p
        LocalDate tomorrow = today.plusDays(1);
        DoctorSchedule futureSchedule = createSchedule(doctor, tomorrow, LocalTime.of(8, 0), LocalTime.of(12, 0));
        TimeSlot futureSlot = createSlot(doctor, futureSchedule, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30));
        Appointment futureApt = createAppointment(patient, doctor, futureSlot, AppointmentStatus.CONFIRMED);

        String rcToken = jwtService.generateAccessToken(rcUser);

        // E2: đánh dấu NO_SHOW quá sớm -> 400 NO_SHOW_TOO_EARLY
        mockMvc.perform(patch("/api/v1/appointments/{id}/no-show", futureApt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rcToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("NO_SHOW_TOO_EARLY"));

        // A1: đánh dấu NO_SHOW thủ công -> 200 NO_SHOW
        mockMvc.perform(patch("/api/v1/appointments/{id}/no-show", manualNoShowApt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rcToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("note", "Bệnh nhân không đến"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_SHOW"));

        // A2 / AC-2: Tác vụ tự động đánh dấu NO_SHOW quét lịch quá 30p
        List<Long> preExistingConfirmedIds = jdbcTemplate.queryForList(
                "SELECT id FROM appointments WHERE status = 'CONFIRMED'",
                Long.class
        ).stream().filter(id -> !createdAppointmentIds.contains(id)).toList();

        try {
            int autoCount = appointmentService.autoMarkNoShowAppointments();
            assertThat(autoCount).isGreaterThanOrEqualTo(1);
            assertThat(appointmentRepository.findById(autoNoShowApt.getId()).orElseThrow().getStatus())
                    .isEqualTo(AppointmentStatus.NO_SHOW);
            assertThat(appointmentRepository.findById(futureApt.getId()).orElseThrow().getStatus())
                    .isEqualTo(AppointmentStatus.CONFIRMED);
        } finally {
            // Khôi phục lại seed appointments (nếu bị auto-no-show ảnh hưởng) để giữ sạch DB cho các test khác
            for (Long seedId : preExistingConfirmedIds) {
                jdbcTemplate.update(
                        "DELETE FROM notifications WHERE appointment_id = ? AND type = ?",
                        seedId,
                        AppointmentNotificationService.TYPE_APPOINTMENT_NO_SHOW
                );
                jdbcTemplate.update(
                        "DELETE FROM system_audit_logs WHERE target_entity = 'Appointment' AND target_id = ? AND action = 'APPOINTMENT_AUTO_NO_SHOW'",
                        String.valueOf(seedId)
                );
                jdbcTemplate.update("UPDATE appointments SET status = 'CONFIRMED' WHERE id = ?", seedId);
            }
        }
    }

    @Test
    @DisplayName("RBAC: PATIENT bị chặn 403 trên check-in, complete, no-show; DOCTOR bị chặn 403 trên check-in & no-show")
    void rbac_forbiddenRolesRejected() throws Exception {
        Doctor doctor = createDoctor();
        Patient patient = createPatient("Bệnh Nhân RBAC");
        LocalDate today = LocalDate.now(clinicClock);
        DoctorSchedule schedule = createSchedule(doctor, today, LocalTime.of(8, 0), LocalTime.of(12, 0));
        TimeSlot slot = createSlot(doctor, schedule, today, LocalTime.of(9, 0), LocalTime.of(9, 30));
        Appointment appointment = createAppointment(patient, doctor, slot, AppointmentStatus.CONFIRMED);

        String patientToken = jwtService.generateAccessToken(patient.getUser());
        String doctorToken = jwtService.generateAccessToken(doctor.getUser());

        mockMvc.perform(patch("/api/v1/appointments/{id}/check-in", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/appointments/{id}/complete", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/appointments/{id}/no-show", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/appointments/{id}/check-in", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/appointments/{id}/no-show", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isForbidden());
    }

    // ==================== HELPERS ====================

    private User createUser(Role role, String fullName) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.saveAndFlush(User.builder()
                .email("t21." + role.name().toLowerCase() + "." + suffix + "@clinic.local")
                .passwordHash(passwordEncoder.encode("Password@123"))
                .fullName(fullName)
                .phone("09" + String.format("%08d", Math.abs(suffix.hashCode()) % 100_000_000))
                .role(role)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    private Patient createPatient(String fullName) {
        User user = createUser(Role.PATIENT, fullName);
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Patient patient = patientRepository.saveAndFlush(Patient.builder()
                .user(user)
                .patientCode("PAT-T21-" + suffix)
                .fullName(fullName)
                .phone(user.getPhone())
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Doctor createDoctor() {
        User user = createUser(Role.DOCTOR, "Bác Sĩ T21");
        Specialty specialty = specialtyRepository.findAll().stream().findFirst().orElseThrow();
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Doctor doctor = doctorRepository.saveAndFlush(Doctor.builder()
                .user(user)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("CCHN-T21-" + suffix)
                .roomNumber("P.305")
                .consultationFee(new BigDecimal("200000"))
                .status(DoctorStatus.ACTIVE)
                .build());
        createdDoctorIds.add(doctor.getId());
        return doctor;
    }

    private DoctorSchedule createSchedule(Doctor doctor, LocalDate date, LocalTime start, LocalTime end) {
        DoctorSchedule schedule = doctorScheduleRepository.saveAndFlush(DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(date)
                .startTime(start)
                .endTime(end)
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(1)
                .build());
        createdScheduleIds.add(schedule.getId());
        return schedule;
    }

    private TimeSlot createSlot(Doctor doctor, DoctorSchedule schedule, LocalDate date, LocalTime start, LocalTime end) {
        TimeSlot slot = timeSlotRepository.saveAndFlush(TimeSlot.builder()
                .schedule(schedule)
                .doctor(doctor)
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .maxPatients(1)
                .bookedCount(1)
                .status(TimeSlotStatus.FULL)
                .build());
        createdSlotIds.add(slot.getId());
        return slot;
    }

    private Appointment createAppointment(Patient patient, Doctor doctor, TimeSlot slot, AppointmentStatus status) {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Appointment appointment = appointmentRepository.saveAndFlush(Appointment.builder()
                .appointmentCode("APT-T21-" + suffix)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Triệu chứng test T21")
                .rescheduleCount(0)
                .requiresReschedule(false)
                .build());
        createdAppointmentIds.add(appointment.getId());
        return appointment;
    }
}
