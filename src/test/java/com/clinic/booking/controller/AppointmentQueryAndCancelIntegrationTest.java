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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T18 (F07): Integration Tests cho GET /api/v1/appointments, GET /api/v1/appointments/{id}
 * và PATCH /api/v1/appointments/{id}/cancel (FR-BOK-02, FR-BOK-03, BR-11, BR-14, BR-18, TC-09).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AppointmentQueryAndCancelIntegrationTest {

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
                .patientCode("PAT-T18-" + suffix)
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Doctor createDoctor(String prefix) {
        User doctorUser = createUser(prefix, Role.DOCTOR);
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();
        Doctor doctor = doctorRepository.save(Doctor.builder()
                .user(doctorUser)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("LIC-T18-" + UUID.randomUUID().toString().substring(0, 8))
                .roomNumber("P.202")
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

    private Appointment createAppointment(Patient patient, Doctor doctor, TimeSlot slot, AppointmentStatus status) {
        String code = "APT-T18-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Appointment appt = appointmentRepository.save(Appointment.builder()
                .appointmentCode(code)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Triệu chứng test T18")
                .rescheduleCount(0)
                .requiresReschedule(Boolean.FALSE)
                .build());
        createdAppointmentIds.add(appt.getId());
        return appt;
    }

    @Test
    @DisplayName("FR-BOK-02: Bệnh nhân xem danh sách cá nhân (chống IDOR khi truyền patientId khác), lọc UPCOMING/HISTORY và cờ canCancel/canReschedule")
    void getAppointments_patientScopedAndFlagsAccurate() throws Exception {
        User userA = createUser("pat-a", Role.PATIENT);
        Patient patientA = createPatient(userA);
        User userB = createUser("pat-b", Role.PATIENT);
        Patient patientB = createPatient(userB);
        Doctor doctor = createDoctor("doc-list");

        LocalDateTime now = LocalDateTime.now(TimeConfig.CLINIC_ZONE);
        // Lịch 1 của A: cách hiện tại > 10 giờ (ngày mai 14:00) -> canCancel=true, canReschedule=true
        LocalDate tomorrow = now.toLocalDate().plusDays(1);
        TimeSlot farSlot = createSlot(doctor, tomorrow, LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.FULL, 1);
        Appointment farAppt = createAppointment(patientA, doctor, farSlot, AppointmentStatus.CONFIRMED);

        // Lịch 2 của A: cách hiện tại 2 giờ -> canCancel=false, canReschedule=false
        LocalDateTime inTwoHours = now.plusHours(2).withSecond(0).withNano(0);
        TimeSlot nearSlot = createSlot(doctor, inTwoHours.toLocalDate(), inTwoHours.toLocalTime(),
                inTwoHours.toLocalTime().plusMinutes(30), TimeSlotStatus.FULL, 1);
        Appointment nearAppt = createAppointment(patientA, doctor, nearSlot, AppointmentStatus.CONFIRMED);

        // Lịch 3 của A: đã hoàn thành (HISTORY)
        LocalDate yesterday = now.toLocalDate().minusDays(1);
        TimeSlot pastSlot = createSlot(doctor, yesterday, LocalTime.of(9, 0), LocalTime.of(9, 30), TimeSlotStatus.FULL, 1);
        Appointment historyAppt = createAppointment(patientA, doctor, pastSlot, AppointmentStatus.COMPLETED);

        // Lịch của B: không bao giờ được lọt vào danh sách của A
        TimeSlot bSlot = createSlot(doctor, tomorrow, LocalTime.of(15, 0), LocalTime.of(15, 30), TimeSlotStatus.FULL, 1);
        createAppointment(patientB, doctor, bSlot, AppointmentStatus.CONFIRMED);

        String tokenA = jwtService.generateAccessToken(userA);

        // Tab UPCOMING + cố tình truyền patientId của B (chống IDOR)
        mockMvc.perform(get("/api/v1/appointments")
                        .param("tab", "UPCOMING")
                        .param("patientId", String.valueOf(patientB.getId()))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[*].patientId", everyItem(is(patientA.getId().intValue()))))
                // Sắp xếp lịch gần nhất trước: nearAppt trước, farAppt sau
                .andExpect(jsonPath("$.content[0].id").value(nearAppt.getId()))
                .andExpect(jsonPath("$.content[0].canCancel").value(false))
                .andExpect(jsonPath("$.content[0].canReschedule").value(false))
                .andExpect(jsonPath("$.content[1].id").value(farAppt.getId()))
                .andExpect(jsonPath("$.content[1].canCancel").value(true))
                .andExpect(jsonPath("$.content[1].canReschedule").value(true));

        // Tab HISTORY
        mockMvc.perform(get("/api/v1/appointments")
                        .param("tab", "HISTORY")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(historyAppt.getId()))
                .andExpect(jsonPath("$.content[0].status").value("COMPLETED"));
    }

    @Test
    @DisplayName("FR-BOK-02 AC-2 & BR-18: Chống IDOR trên GET /api/v1/appointments/{id} cho Bệnh nhân và Bác sĩ")
    void getAppointmentDetail_idorProtectionForPatientAndDoctor() throws Exception {
        User userA = createUser("pat-idor-a", Role.PATIENT);
        Patient patientA = createPatient(userA);
        User userB = createUser("pat-idor-b", Role.PATIENT);
        Patient patientB = createPatient(userB);
        Doctor doctorA = createDoctor("doc-idor-a");
        Doctor doctorB = createDoctor("doc-idor-b");
        User receptionist = createUser("rc-idor", Role.RECEPTIONIST);

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        TimeSlot slot = createSlot(doctorA, tomorrow, LocalTime.of(10, 0), LocalTime.of(10, 30), TimeSlotStatus.FULL, 1);
        Appointment apptOfB = createAppointment(patientB, doctorA, slot, AppointmentStatus.CONFIRMED);

        String tokenA = jwtService.generateAccessToken(userA);
        String tokenB = jwtService.generateAccessToken(userB);
        String tokenDocA = jwtService.generateAccessToken(doctorA.getUser());
        String tokenDocB = jwtService.generateAccessToken(doctorB.getUser());
        String tokenRc = jwtService.generateAccessToken(receptionist);

        // Bệnh nhân B xem lịch của chính mình -> 200 OK
        mockMvc.perform(get("/api/v1/appointments/{id}", apptOfB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(apptOfB.getId()))
                .andExpect(jsonPath("$.patientId").value(patientB.getId()));

        // Bệnh nhân A cố xem lịch của Bệnh nhân B -> 403 Forbidden
        mockMvc.perform(get("/api/v1/appointments/{id}", apptOfB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // Bác sĩ A xem lịch phân công cho mình -> 200 OK
        mockMvc.perform(get("/api/v1/appointments/{id}", apptOfB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenDocA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(apptOfB.getId()));

        // Bác sĩ B xem lịch của Bác sĩ A -> 403 Forbidden
        mockMvc.perform(get("/api/v1/appointments/{id}", apptOfB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenDocB))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // Lễ tân xem chi tiết lịch bất kỳ -> 200 OK
        mockMvc.perform(get("/api/v1/appointments/{id}", apptOfB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenRc))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canCancel").value(true));
    }

    @Test
    @DisplayName("FR-BOK-03 AC-1: Bệnh nhân hủy lịch CONFIRMED > 4h giải phóng slot FULL -> AVAILABLE và gửi thông báo")
    void cancelAppointment_patientOver4Hours_cancelsReleasesSlotAndNotifies() throws Exception {
        User patientUser = createUser("pat-cancel-ok", Role.PATIENT);
        Patient patient = createPatient(patientUser);
        Doctor doctor = createDoctor("doc-cancel-ok");

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        TimeSlot slot = createSlot(doctor, tomorrow, LocalTime.of(14, 0), LocalTime.of(14, 30), TimeSlotStatus.FULL, 1);
        Appointment appt = createAppointment(patient, doctor, slot, AppointmentStatus.CONFIRMED);

        String token = jwtService.generateAccessToken(patientUser);

        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", appt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "cancelReason", "Bận công việc đột xuất không thể đến khám"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Bận công việc đột xuất không thể đến khám"))
                .andExpect(jsonPath("$.cancelledBy").value(patientUser.getId()))
                .andExpect(jsonPath("$.cancelledAt").isNotEmpty())
                .andExpect(jsonPath("$.canCancel").value(false));

        TimeSlot refreshedSlot = timeSlotRepository.findById(slot.getId()).orElseThrow();
        assertThat(refreshedSlot.getBookedCount()).isZero();
        assertThat(refreshedSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);

        List<Notification> patientNotis = notificationRepository.findByUserIdOrderByCreatedAtDesc(patientUser.getId());
        assertThat(patientNotis)
                .anyMatch(n -> AppointmentNotificationService.TYPE_APPOINTMENT_CANCELLED.equals(n.getType()));

        List<Notification> doctorNotis = notificationRepository.findByUserIdOrderByCreatedAtDesc(doctor.getUser().getId());
        assertThat(doctorNotis)
                .anyMatch(n -> AppointmentNotificationService.TYPE_APPOINTMENT_CANCELLED.equals(n.getType()));
    }

    @Test
    @DisplayName("FR-BOK-03 AC-2 (TC-09) & A1: Bệnh nhân bị chặn hủy < 4h (400), nhưng Lễ tân hủy được (200)")
    void cancelAppointment_under4Hours_blockedForPatientButAllowedForReceptionist() throws Exception {
        User patientUser = createUser("pat-cancel-4h", Role.PATIENT);
        Patient patient = createPatient(patientUser);
        User receptionist = createUser("rc-cancel-4h", Role.RECEPTIONIST);
        Doctor doctor = createDoctor("doc-cancel-4h");

        LocalDateTime inTwoHours = LocalDateTime.now(TimeConfig.CLINIC_ZONE).plusHours(2).withSecond(0).withNano(0);
        TimeSlot slot = createSlot(doctor, inTwoHours.toLocalDate(), inTwoHours.toLocalTime(),
                inTwoHours.toLocalTime().plusMinutes(30), TimeSlotStatus.FULL, 1);
        Appointment appt = createAppointment(patient, doctor, slot, AppointmentStatus.CONFIRMED);

        String patientToken = jwtService.generateAccessToken(patientUser);
        String receptionistToken = jwtService.generateAccessToken(receptionist);

        // Bệnh nhân hủy khi còn 2 giờ -> 400 CANCEL_DEADLINE_EXCEEDED
        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", appt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "cancelReason", "Có việc gấp muốn hủy sát giờ"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANCEL_DEADLINE_EXCEEDED"));

        // Kiểm tra DB chưa thay đổi
        Appointment unchanged = appointmentRepository.findById(appt.getId()).orElseThrow();
        assertThat(unchanged.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(timeSlotRepository.findById(slot.getId()).orElseThrow().getBookedCount()).isEqualTo(1);

        // Lễ tân hủy thay khi còn 2 giờ -> 200 OK
        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", appt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "cancelReason", "Bệnh nhân gọi điện qua hotline xin hủy"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledBy").value(receptionist.getId()));

        TimeSlot releasedSlot = timeSlotRepository.findById(slot.getId()).orElseThrow();
        assertThat(releasedSlot.getBookedCount()).isZero();
        assertThat(releasedSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
    }

    @Test
    @DisplayName("FR-BOK-03 Validation & RBAC: cancelReason < 5 ký tự -> 400, Bác sĩ hủy -> 403, CHECKED_IN -> 400")
    void cancelAppointment_validationRbacAndInvalidState() throws Exception {
        User patientUser = createUser("pat-cancel-val", Role.PATIENT);
        Patient patient = createPatient(patientUser);
        Doctor doctor = createDoctor("doc-cancel-val");

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        TimeSlot slot = createSlot(doctor, tomorrow, LocalTime.of(11, 0), LocalTime.of(11, 30), TimeSlotStatus.FULL, 1);
        Appointment checkedInAppt = createAppointment(patient, doctor, slot, AppointmentStatus.CHECKED_IN);

        String patientToken = jwtService.generateAccessToken(patientUser);
        String doctorToken = jwtService.generateAccessToken(doctor.getUser());

        // Validation: cancelReason quá ngắn (< 5 ký tự)
        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", checkedInAppt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "Bận"))))
                .andExpect(status().isBadRequest());

        // RBAC: DOCTOR không có quyền gọi API hủy -> 403
        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", checkedInAppt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "Bác sĩ thử hủy lịch"))))
                .andExpect(status().isForbidden());

        // BR-14: Lịch đang CHECKED_IN không được hủy -> 400 INVALID_STATUS_TRANSITION
        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", checkedInAppt.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "Muốn hủy sau khi đã check-in"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATUS_TRANSITION"));
    }
}
