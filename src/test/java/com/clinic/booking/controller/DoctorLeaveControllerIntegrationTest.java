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
import com.clinic.booking.repository.DoctorLeaveRepository;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.DoctorScheduleRepository;
import com.clinic.booking.repository.NotificationRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
import com.clinic.booking.service.LeaveNotificationService;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
class DoctorLeaveControllerIntegrationTest {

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
    private PatientRepository patientRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorScheduleRepository doctorScheduleRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private DoctorLeaveRepository doctorLeaveRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private final List<Long> createdNotificationIds = new ArrayList<>();
    private final List<Long> createdAppointmentIds = new ArrayList<>();
    private final List<Long> createdLeaveIds = new ArrayList<>();
    private final List<Long> createdSlotIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();
    private final List<Long> createdDoctorIds = new ArrayList<>();
    private final List<Long> createdPatientIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdSpecialtyIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        if (!createdAppointmentIds.isEmpty()) {
            List<Notification> relatedNotifications = notificationRepository.findByAppointmentIdIn(createdAppointmentIds);
            notificationRepository.deleteAll(relatedNotifications);
        }
        if (!createdNotificationIds.isEmpty()) {
            notificationRepository.deleteAllById(createdNotificationIds);
            createdNotificationIds.clear();
        }
        if (!createdAppointmentIds.isEmpty()) {
            appointmentRepository.deleteAllById(createdAppointmentIds);
            createdAppointmentIds.clear();
        }
        if (!createdLeaveIds.isEmpty()) {
            for (Long leaveId : createdLeaveIds) {
                jdbcTemplate.update(
                        "DELETE FROM system_audit_logs WHERE target_entity = 'doctor_leaves' AND target_id = ?",
                        String.valueOf(leaveId)
                );
            }
            doctorLeaveRepository.deleteAllById(createdLeaveIds);
            createdLeaveIds.clear();
        }
        if (!createdSlotIds.isEmpty()) {
            timeSlotRepository.deleteAllById(createdSlotIds);
            createdSlotIds.clear();
        }
        if (!createdScheduleIds.isEmpty()) {
            doctorScheduleRepository.deleteAllById(createdScheduleIds);
            createdScheduleIds.clear();
        }
        if (!createdDoctorIds.isEmpty()) {
            doctorRepository.deleteAllById(createdDoctorIds);
            createdDoctorIds.clear();
        }
        if (!createdPatientIds.isEmpty()) {
            patientRepository.deleteAllById(createdPatientIds);
            createdPatientIds.clear();
        }
        if (!createdUserIds.isEmpty()) {
            for (Long userId : createdUserIds) {
                jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", userId);
                jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", userId);
            }
            userRepository.deleteAllById(createdUserIds);
            createdUserIds.clear();
        }
        if (!createdSpecialtyIds.isEmpty()) {
            specialtyRepository.deleteAllById(createdSpecialtyIds);
            createdSpecialtyIds.clear();
        }
    }

    @Test
    void tc06_adminCreatesEmergencyLeave_blocksSlots_marksRequiresReschedule_notifiesAndHidesFromPublic() throws Exception {
        Doctor doctor = createTestDoctor("T14TC06");
        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(2);
        List<TimeSlot> slots = createAfternoonShiftWithSlots(doctor, tomorrow);

        Patient patient1 = createTestPatient("T14P1");
        Patient patient2 = createTestPatient("T14P2");
        Appointment apt1 = createAppointment("APT-T14-0001", patient1, doctor, slots.get(0), AppointmentStatus.CONFIRMED);
        Appointment apt2 = createAppointment("APT-T14-0002", patient2, doctor, slots.get(1), AppointmentStatus.CONFIRMED);

        String adminToken = bearerTokenFor("admin@clinic.local");

        // Step 3 preview impact before submitting
        mockMvc.perform(get("/api/v1/doctor-leaves/impact-preview")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .param("doctorId", String.valueOf(doctor.getId()))
                        .param("startDateTime", LocalDateTime.of(tomorrow, LocalTime.of(13, 30)).toString())
                        .param("endDateTime", LocalDateTime.of(tomorrow, LocalTime.of(17, 30)).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overlappingSlotCount").value(8))
                .andExpect(jsonPath("$.affectedAppointmentCount").value(2))
                .andExpect(jsonPath("$.affectedAppointmentCodes", hasSize(2)))
                .andExpect(jsonPath("$.hasCheckedInAppointments").value(false));

        // TC-06: Admin creates emergency leave for tomorrow afternoon
        String payload = """
                {
                  "doctorId": %d,
                  "leaveType": "EMERGENCY",
                  "startDateTime": "%s",
                  "endDateTime": "%s",
                  "reason": "Bác sĩ có lịch hội chẩn cấp cứu đột xuất tại bệnh viện tuyến trên"
                }
                """.formatted(
                doctor.getId(),
                LocalDateTime.of(tomorrow, LocalTime.of(13, 30)),
                LocalDateTime.of(tomorrow, LocalTime.of(17, 30))
        );

        MvcResult result = mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.blockedSlotCount").value(8))
                .andExpect(jsonPath("$.affectedAppointmentCount").value(2))
                .andExpect(jsonPath("$.affectedAppointmentIds", hasSize(2)))
                .andExpect(jsonPath("$.affectedAppointmentCodes[0]").value("APT-T14-0001"))
                .andExpect(jsonPath("$.affectedAppointmentCodes[1]").value("APT-T14-0002"))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        createdLeaveIds.add(body.get("id").asLong());

        // Verify all 8 afternoon slots are BLOCKED in DB
        List<TimeSlot> updatedSlots = timeSlotRepository.findAllById(slots.stream().map(TimeSlot::getId).toList());
        assertThat(updatedSlots).allMatch(s -> s.getStatus() == TimeSlotStatus.BLOCKED);

        // Verify public doctor slot API no longer shows any available slot for that afternoon
        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // Verify both appointments are flagged requires_reschedule = true
        Appointment reloaded1 = appointmentRepository.findById(apt1.getId()).orElseThrow();
        Appointment reloaded2 = appointmentRepository.findById(apt2.getId()).orElseThrow();
        assertThat(reloaded1.getRequiresReschedule()).isTrue();
        assertThat(reloaded2.getRequiresReschedule()).isTrue();

        // Verify both patients AND active receptionist received In-app notifications (BR-13)
        List<Notification> patientNotifs = notificationRepository.findByTypeAndAppointmentIdIn(
                LeaveNotificationService.TYPE_DOCTOR_LEAVE_AFFECTED,
                List.of(apt1.getId(), apt2.getId())
        );
        assertThat(patientNotifs).hasSize(2);
        assertThat(patientNotifs.stream().map(n -> n.getUser().getId()).toList())
                .containsExactlyInAnyOrder(patient1.getUser().getId(), patient2.getUser().getId());

        List<Notification> receptionNotifs = notificationRepository.findByTypeAndAppointmentIdIn(
                LeaveNotificationService.TYPE_DOCTOR_LEAVE_RECEPTION_ALERT,
                List.of(apt1.getId(), apt2.getId())
        );
        assertThat(receptionNotifs).isNotEmpty();
    }

    @Test
    void doctorRequestsPlannedLeave_thenAdminApprovesWithNoAffectedAppointments_ac2() throws Exception {
        Doctor doctor = createTestDoctor("T14AC2");
        LocalDate targetDate = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(4);
        List<TimeSlot> slots = createAfternoonShiftWithSlots(doctor, targetDate);

        String doctorToken = "Bearer " + jwtService.generateAccessToken(doctor.getUser());
        String adminToken = bearerTokenFor("admin@clinic.local");

        // Doctor submits PLANNED leave without passing doctorId (matches SCR-08 doctorApi.ts)
        String doctorPayload = """
                {
                  "leaveType": "PLANNED",
                  "startDateTime": "%s",
                  "endDateTime": "%s",
                  "reason": "Tham gia hội thảo chuyên môn y khoa định kỳ"
                }
                """.formatted(
                LocalDateTime.of(targetDate, LocalTime.of(13, 30)),
                LocalDateTime.of(targetDate, LocalTime.of(17, 30))
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(doctorPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.blockedSlotCount").value(0))
                .andExpect(jsonPath("$.affectedAppointmentIds", hasSize(0)))
                .andReturn();

        Long leaveId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asLong();
        createdLeaveIds.add(leaveId);

        // Slots remain AVAILABLE while PENDING
        assertThat(timeSlotRepository.findAllById(slots.stream().map(TimeSlot::getId).toList()))
                .allMatch(s -> s.getStatus() == TimeSlotStatus.AVAILABLE);

        // Doctor lists own leaves
        mockMvc.perform(get("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, doctorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(leaveId));

        // Admin approves leave (no body required, matches adminApi.ts)
        mockMvc.perform(patch("/api/v1/doctor-leaves/{id}/approve", leaveId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.blockedSlotCount").value(8))
                .andExpect(jsonPath("$.affectedAppointmentCount").value(0))
                .andExpect(jsonPath("$.affectedAppointmentIds", hasSize(0)));

        // All 8 empty slots are now BLOCKED
        assertThat(timeSlotRepository.findAllById(slots.stream().map(TimeSlot::getId).toList()))
                .allMatch(s -> s.getStatus() == TimeSlotStatus.BLOCKED);
    }

    @Test
    void receptionistEmergencyCancelAction_andAdminRejectFlow() throws Exception {
        Doctor doctor = createTestDoctor("T14RC");
        LocalDate date1 = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(5);
        LocalDate date2 = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(6);
        List<TimeSlot> slots1 = createAfternoonShiftWithSlots(doctor, date1);
        List<TimeSlot> slots2 = createAfternoonShiftWithSlots(doctor, date2);

        Patient patient = createTestPatient("T14PRC");
        Appointment apt = createAppointment("APT-T14-RC01", patient, doctor, slots1.get(0), AppointmentStatus.PENDING);

        String receptionToken = bearerTokenFor("reception@clinic.local");
        String adminToken = bearerTokenFor("admin@clinic.local");

        // Receptionist enters EMERGENCY leave with CANCEL_APPOINTMENTS
        String emergencyPayload = """
                {
                  "doctorId": %d,
                  "leaveType": "EMERGENCY",
                  "startDateTime": "%s",
                  "endDateTime": "%s",
                  "reason": "Bác sĩ sốt cao phải nghỉ khám buổi chiều",
                  "affectedAppointmentAction": "CANCEL_APPOINTMENTS"
                }
                """.formatted(
                doctor.getId(),
                LocalDateTime.of(date1, LocalTime.of(13, 30)),
                LocalDateTime.of(date1, LocalTime.of(15, 0))
        );

        MvcResult emergencyRes = mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, receptionToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(emergencyPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.affectedAppointmentCount").value(1))
                .andReturn();
        createdLeaveIds.add(objectMapper.readTree(emergencyRes.getResponse().getContentAsString()).get("id").asLong());

        Appointment reloadedApt = appointmentRepository.findById(apt.getId()).orElseThrow();
        assertThat(reloadedApt.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(reloadedApt.getCancelReason()).startsWith("Bác sĩ nghỉ đột xuất:");
        TimeSlot reloadedSlot = timeSlotRepository.findById(slots1.get(0).getId()).orElseThrow();
        assertThat(reloadedSlot.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
        assertThat(reloadedSlot.getBookedCount()).isZero();

        // Receptionist enters PLANNED leave -> PENDING, then Admin rejects -> REJECTED
        String plannedPayload = """
                {
                  "doctorId": %d,
                  "leaveType": "PLANNED",
                  "startDateTime": "%s",
                  "endDateTime": "%s",
                  "reason": "Đăng ký nghỉ phép dự kiến tuần sau"
                }
                """.formatted(
                doctor.getId(),
                LocalDateTime.of(date2, LocalTime.of(13, 30)),
                LocalDateTime.of(date2, LocalTime.of(17, 30))
        );

        MvcResult plannedRes = mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, receptionToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(plannedPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        Long plannedLeaveId = objectMapper.readTree(plannedRes.getResponse().getContentAsString()).get("id").asLong();
        createdLeaveIds.add(plannedLeaveId);

        mockMvc.perform(patch("/api/v1/doctor-leaves/{id}/reject", plannedLeaveId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        assertThat(timeSlotRepository.findAllById(slots2.stream().map(TimeSlot::getId).toList()))
                .allMatch(s -> s.getStatus() == TimeSlotStatus.AVAILABLE);
    }

    @Test
    void exceptionFlows_e1InvalidOrPastRange_andE2CheckedInConflict() throws Exception {
        Doctor doctor = createTestDoctor("T14ERR");
        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(2);
        List<TimeSlot> slots = createAfternoonShiftWithSlots(doctor, tomorrow);
        Patient patient = createTestPatient("T14PERR");
        createAppointment("APT-T14-CHK1", patient, doctor, slots.get(0), AppointmentStatus.CHECKED_IN);

        String adminToken = bearerTokenFor("admin@clinic.local");

        // E1: endDateTime <= startDateTime
        mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "leaveType": "EMERGENCY",
                                  "startDateTime": "%s",
                                  "endDateTime": "%s",
                                  "reason": "Thời gian kết thúc nhỏ hơn bắt đầu"
                                }
                                """.formatted(
                                doctor.getId(),
                                LocalDateTime.of(tomorrow, LocalTime.of(15, 0)),
                                LocalDateTime.of(tomorrow, LocalTime.of(14, 0))
                        )))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_LEAVE_TIME_RANGE"));

        // E1: past range
        LocalDate yesterday = LocalDate.now(TimeConfig.CLINIC_ZONE).minusDays(1);
        mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "leaveType": "PLANNED",
                                  "startDateTime": "%s",
                                  "endDateTime": "%s",
                                  "reason": "Khoảng thời gian trong quá khứ"
                                }
                                """.formatted(
                                doctor.getId(),
                                LocalDateTime.of(yesterday, LocalTime.of(8, 0)),
                                LocalDateTime.of(yesterday, LocalTime.of(12, 0))
                        )))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PAST_LEAVE_NOT_ALLOWED"));

        // E2: slot has CHECKED_IN appointment -> 409 Conflict
        mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "leaveType": "EMERGENCY",
                                  "startDateTime": "%s",
                                  "endDateTime": "%s",
                                  "reason": "Nghỉ đột xuất trùng ca đang khám dở"
                                }
                                """.formatted(
                                doctor.getId(),
                                LocalDateTime.of(tomorrow, LocalTime.of(13, 30)),
                                LocalDateTime.of(tomorrow, LocalTime.of(15, 0))
                        )))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SLOT_HAS_CHECKED_IN_APPOINTMENT"));
    }

    @Test
    void rbacAndOwnershipGuards_enforce401And403() throws Exception {
        Doctor doctor1 = createTestDoctor("T14RB1");
        Doctor doctor2 = createTestDoctor("T14RB2");
        LocalDate targetDate = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(7);

        String patientToken = bearerTokenFor("patient1@clinic.local");
        String receptionToken = bearerTokenFor("reception@clinic.local");
        String doctor1Token = "Bearer " + jwtService.generateAccessToken(doctor1.getUser());

        // 401 Unauthenticated
        mockMvc.perform(get("/api/v1/doctor-leaves"))
                .andExpect(status().isUnauthorized());

        // 403 Patient cannot list or create doctor leaves
        mockMvc.perform(get("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, patientToken))
                .andExpect(status().isForbidden());

        // 403 Receptionist cannot approve or reject leaves
        mockMvc.perform(patch("/api/v1/doctor-leaves/999/approve")
                        .header(HttpHeaders.AUTHORIZATION, receptionToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/doctor-leaves/999/reject")
                        .header(HttpHeaders.AUTHORIZATION, receptionToken))
                .andExpect(status().isForbidden());

        // 403 Doctor1 cannot submit leave for Doctor2
        mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, doctor1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "leaveType": "PLANNED",
                                  "startDateTime": "%s",
                                  "endDateTime": "%s",
                                  "reason": "Đăng ký nghỉ phép cho bác sĩ khác"
                                }
                                """.formatted(
                                doctor2.getId(),
                                LocalDateTime.of(targetDate, LocalTime.of(8, 0)),
                                LocalDateTime.of(targetDate, LocalTime.of(12, 0))
                        )))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("DOCTOR_CANNOT_MANAGE_OTHER_LEAVE"));
    }

    private Doctor createTestDoctor(String suffix) {
        Specialty specialty = specialtyRepository.save(Specialty.builder()
                .code("SP_" + suffix)
                .name("Chuyên khoa " + suffix)
                .description("Mô tả chuyên khoa kiểm thử " + suffix)
                .isActive(true)
                .build());
        createdSpecialtyIds.add(specialty.getId());

        User doctorUser = userRepository.save(User.builder()
                .email("doc." + suffix.toLowerCase() + "@clinic.local")
                .passwordHash(passwordEncoder.encode("Doctor@123"))
                .fullName("BS. Kiểm thử " + suffix)
                .phone("0910000001")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(doctorUser.getId());

        Doctor doctor = doctorRepository.save(Doctor.builder()
                .user(doctorUser)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("CCHN-" + suffix)
                .yearsOfExperience(8)
                .consultationFee(BigDecimal.valueOf(250000))
                .roomNumber("P.301")
                .status(DoctorStatus.ACTIVE)
                .build());
        createdDoctorIds.add(doctor.getId());
        return doctor;
    }

    private Patient createTestPatient(String suffix) {
        User user = userRepository.save(User.builder()
                .email("pat." + suffix.toLowerCase() + "@clinic.local")
                .passwordHash(passwordEncoder.encode("Patient@123"))
                .fullName("Bệnh nhân " + suffix)
                .phone("0988000001")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(user.getId());

        Patient patient = patientRepository.save(Patient.builder()
                .user(user)
                .patientCode("PAT-" + suffix)
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .bloodType("O+")
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private List<TimeSlot> createAfternoonShiftWithSlots(Doctor doctor, LocalDate date) {
        DoctorSchedule schedule = doctorScheduleRepository.save(DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(date)
                .startTime(LocalTime.of(13, 30))
                .endTime(LocalTime.of(17, 30))
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(1)
                .build());
        createdScheduleIds.add(schedule.getId());

        List<TimeSlot> slots = new ArrayList<>();
        LocalTime cursor = LocalTime.of(13, 30);
        while (cursor.isBefore(LocalTime.of(17, 30))) {
            LocalTime next = cursor.plusMinutes(30);
            TimeSlot slot = timeSlotRepository.save(TimeSlot.builder()
                    .schedule(schedule)
                    .doctor(doctor)
                    .slotDate(date)
                    .startTime(cursor)
                    .endTime(next)
                    .maxPatients(1)
                    .bookedCount(0)
                    .status(TimeSlotStatus.AVAILABLE)
                    .build());
            createdSlotIds.add(slot.getId());
            slots.add(slot);
            cursor = next;
        }
        return slots;
    }

    private Appointment createAppointment(
            String code,
            Patient patient,
            Doctor doctor,
            TimeSlot slot,
            AppointmentStatus status
    ) {
        slot.setBookedCount(1);
        slot.setStatus(TimeSlotStatus.FULL);
        timeSlotRepository.save(slot);

        Appointment appointment = appointmentRepository.save(Appointment.builder()
                .appointmentCode(code)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Triệu chứng kiểm thử T14")
                .requiresReschedule(false)
                .build());
        createdAppointmentIds.add(appointment.getId());
        return appointment;
    }

    private String bearerTokenFor(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return "Bearer " + jwtService.generateAccessToken(user);
    }
}
