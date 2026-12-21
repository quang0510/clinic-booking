package com.clinic.booking.controller;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T16 (F06): Cross-module End-to-End Integration Tests for PAT, DOC, SCH, and Emergency Leave.
 * Explicitly verifies SRS test cases TC-03, TC-04, TC-05, TC-06 and rules BR-05, BR-06, BR-07, BR-08, BR-13, BR-18.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PatDocSchEndToEndIntegrationTest {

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

    private final List<Long> createdAppointmentIds = new ArrayList<>();
    private final List<Long> createdLeaveIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();
    private final List<Long> createdDoctorIds = new ArrayList<>();
    private final List<Long> createdPatientIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdSpecialtyIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        if (!createdAppointmentIds.isEmpty()) {
            List<Notification> related = notificationRepository.findByAppointmentIdIn(createdAppointmentIds);
            notificationRepository.deleteAll(related);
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
        if (!createdScheduleIds.isEmpty()) {
            List<TimeSlot> slots = timeSlotRepository.findByScheduleIdInOrderBySlotDateAscStartTimeAsc(createdScheduleIds);
            timeSlotRepository.deleteAll(slots);
            doctorScheduleRepository.deleteAllById(createdScheduleIds);
            createdScheduleIds.clear();
        }
        if (!createdDoctorIds.isEmpty()) {
            for (Long docId : createdDoctorIds) {
                jdbcTemplate.update("DELETE FROM system_audit_logs WHERE target_entity = 'DOCTOR' AND target_id = ?", String.valueOf(docId));
            }
            doctorRepository.deleteAllById(createdDoctorIds);
            createdDoctorIds.clear();
        }
        if (!createdPatientIds.isEmpty()) {
            for (Long patId : createdPatientIds) {
                jdbcTemplate.update("DELETE FROM system_audit_logs WHERE target_entity = 'PATIENTS' AND target_id = ?", String.valueOf(patId));
            }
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
            for (Long specId : createdSpecialtyIds) {
                jdbcTemplate.update("DELETE FROM system_audit_logs WHERE target_entity = 'SPECIALTY' AND target_id = ?", String.valueOf(specId));
            }
            specialtyRepository.deleteAllById(createdSpecialtyIds);
            createdSpecialtyIds.clear();
        }
    }

    @Test
    @DisplayName("TC-03 (PAT): Bệnh nhân cập nhật dị ứng Penicillin, Lễ tân tạo khách walk-in không email & bảo vệ BR-05/BR-18")
    void tc03_patientUpdatesAllergies_receptionistCreatesWalkIn_andBr05Br18Enforced() throws Exception {
        Patient patient = createTestPatient("T16TC03");
        String patientToken = "Bearer " + jwtService.generateAccessToken(patient.getUser());
        String receptionToken = bearerTokenFor("reception@clinic.local");
        String adminToken = bearerTokenFor("admin@clinic.local");

        // 1. PT cập nhật allergies = "Penicillin" (FR-PAT-01, TC-03)
        mockMvc.perform(put("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Nguyễn Văn T16",
                                  "phone": "0912345678",
                                  "dateOfBirth": "1992-08-15",
                                  "gender": "MALE",
                                  "address": "45 Trần Hưng Đạo, Hà Nội",
                                  "bloodType": "A+",
                                  "allergies": "Penicillin",
                                  "chronicConditions": "Không",
                                  "emergencyContactName": "Nguyễn Thị B",
                                  "emergencyContactPhone": "0912345679"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allergies").value("Penicillin"))
                .andExpect(jsonPath("$.bloodType").value("A+"))
                .andExpect(jsonPath("$.fullName").value("Nguyễn Văn T16"));

        // Xác nhận đồng bộ sang users
        User syncedUser = userRepository.findById(patient.getUser().getId()).orElseThrow();
        assertThat(syncedUser.getFullName()).isEqualTo("Nguyễn Văn T16");
        assertThat(syncedUser.getPhone()).isEqualTo("0912345678");

        // 2. RC tạo khách walk-in không có email (FR-PAT-02, TC-03)
        MvcResult walkInRes = mockMvc.perform(post("/api/v1/patients")
                        .header(HttpHeaders.AUTHORIZATION, receptionToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Khách WalkIn T16",
                                  "phone": "0987654321",
                                  "dateOfBirth": "1985-03-20",
                                  "gender": "FEMALE",
                                  "address": "12 Lý Thường Kiệt"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.patientCode", containsString("PAT-")))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.isWalkIn").value(true))
                .andReturn();

        Long walkInId = objectMapper.readTree(walkInRes.getResponse().getContentAsString()).get("id").asLong();
        createdPatientIds.add(walkInId);

        // 3. RC tra cứu khách walk-in theo SĐT — không lộ chẩn đoán hay đơn thuốc (BR-18)
        mockMvc.perform(get("/api/v1/patients")
                        .header(HttpHeaders.AUTHORIZATION, receptionToken)
                        .param("keyword", "0987654321"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].fullName").value("Khách WalkIn T16"))
                .andExpect(jsonPath("$.content[0].diagnosis").doesNotExist())
                .andExpect(jsonPath("$.content[0].prescriptions").doesNotExist());

        // 4. BR-05: Admin xóa được khách walk-in chưa có lịch khám -> 200 OK
        mockMvc.perform(delete("/api/v1/patients/{id}", walkInId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk());
        createdPatientIds.remove(walkInId);
        assertThat(patientRepository.findById(walkInId)).isEmpty();
    }

    @Test
    @DisplayName("TC-04 (DOC): Chặn vô hiệu hóa chuyên khoa còn lịch tương lai (BR-06) & ẩn bác sĩ khỏi Public khi tắt thành công")
    void tc04_specialtyDeactivationGuardBr06_andPublicDirectoryVisibility() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");
        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(2);

        // 1. Tạo chuyên khoa + bác sĩ + ca làm việc qua API thật
        MvcResult specRes = mockMvc.perform(post("/api/v1/specialties")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "T16_CARDIO",
                                  "name": "Nội Tim mạch T16",
                                  "description": "Chuyên khoa kiểm thử TC-04 cho luồng đặt lịch và quy tắc BR-06."
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        Long specialtyId = objectMapper.readTree(specRes.getResponse().getContentAsString()).get("id").asLong();
        createdSpecialtyIds.add(specialtyId);

        User doctorUser = userRepository.save(User.builder()
                .email("doc.t16tc04@clinic.local")
                .passwordHash(passwordEncoder.encode("Doctor@123"))
                .fullName("BS. Tim Mạch T16")
                .phone("0916000004")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(doctorUser.getId());

        MvcResult docRes = mockMvc.perform(post("/api/v1/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": %d,
                                  "specialtyId": %d,
                                  "title": "PGS.TS.BS",
                                  "licenseNumber": "CCHN-T16-TC04",
                                  "yearsOfExperience": 15,
                                  "consultationFee": 350000,
                                  "roomNumber": "P.401"
                                }
                                """.formatted(doctorUser.getId(), specialtyId)))
                .andExpect(status().isCreated())
                .andReturn();
        Long doctorId = objectMapper.readTree(docRes.getResponse().getContentAsString()).get("id").asLong();
        createdDoctorIds.add(doctorId);

        // Tạo ca khám sáng ngày mai để sinh slot
        MvcResult schRes = mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "mode": "SINGLE",
                                  "workDate": "%s",
                                  "startTime": "08:00",
                                  "endTime": "10:00",
                                  "slotDurationMinutes": 30,
                                  "maxPatientsPerSlot": 1
                                }
                                """.formatted(doctorId, tomorrow)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode schJson = objectMapper.readTree(schRes.getResponse().getContentAsString());
        Long scheduleId = schJson.get("schedules").get(0).get("id").asLong();
        Long firstSlotId = schJson.get("schedules").get(0).get("slots").get(0).get("id").asLong();
        createdScheduleIds.add(scheduleId);

        // Tạo 1 lịch CONFIRMED ngày mai cho bác sĩ này
        Doctor doctor = doctorRepository.findById(doctorId).orElseThrow();
        TimeSlot firstSlot = timeSlotRepository.findById(firstSlotId).orElseThrow();
        Patient patient = createTestPatient("T16TC04");
        Appointment confirmedApt = createAppointment("APT-T16-TC04", patient, doctor, firstSlot, AppointmentStatus.CONFIRMED);

        // Public API thấy bác sĩ và 3 slot còn trống (BR-08)
        mockMvc.perform(get("/api/v1/doctors")
                        .param("specialtyId", String.valueOf(specialtyId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(doctorId.intValue())));

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctorId)
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        // TC-04: Admin tắt chuyên khoa khi đang có 1 lịch CONFIRMED ngày mai -> 400 Bad Request (BR-06)
        mockMvc.perform(patch("/api/v1/specialties/{id}/status", specialtyId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isActive\": false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SPECIALTY_HAS_UPCOMING_APPOINTMENTS"));

        assertThat(specialtyRepository.findById(specialtyId).orElseThrow().getIsActive()).isTrue();

        // Khi lịch hẹn chuyển sang CANCELLED -> không còn lịch tương lai -> tắt chuyên khoa thành công
        confirmedApt.setStatus(AppointmentStatus.CANCELLED);
        appointmentRepository.save(confirmedApt);

        mockMvc.perform(patch("/api/v1/specialties/{id}/status", specialtyId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isActive\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));

        // Bác sĩ thuộc chuyên khoa INACTIVE lập tức ẩn khỏi Public Directory (BR-06, FR-DOC-03)
        mockMvc.perform(get("/api/v1/doctors")
                        .param("specialtyId", String.valueOf(specialtyId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/doctors/{id}", doctorId))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("TC-05 (SCH): Tạo ca 08:00-12:00 sinh 8 slot, chặn mọi dạng chồng ca (BR-07), cho phép ca liền kề & khóa thủ công")
    void tc05_scheduleCreationOverlapBoundariesAndManualSlotToggle() throws Exception {
        Doctor doctor = createTestDoctor("T16TC05");
        String adminToken = bearerTokenFor("admin@clinic.local");
        LocalDate targetDate = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(3);

        // 1. Tạo ca 08:00-12:00 (30p) -> đúng 8 slot
        MvcResult created = mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "mode": "SINGLE",
                                  "workDate": "%s",
                                  "startTime": "08:00",
                                  "endTime": "12:00",
                                  "slotDurationMinutes": 30,
                                  "maxPatientsPerSlot": 1
                                }
                                """.formatted(doctor.getId(), targetDate)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalGeneratedSlots").value(8))
                .andExpect(jsonPath("$.schedules[0].slots", hasSize(8)))
                .andReturn();

        JsonNode createdBody = objectMapper.readTree(created.getResponse().getContentAsString());
        Long morningScheduleId = createdBody.get("schedules").get(0).get("id").asLong();
        Long firstSlotId = createdBody.get("schedules").get(0).get("slots").get(0).get("id").asLong();
        createdScheduleIds.add(morningScheduleId);

        // 2. Chặn 3 dạng chồng ca (BR-07): giao một phần (11:00-14:00), lồng bên trong (09:00-10:00), bao trùm (07:00-13:00)
        for (String[] overlap : new String[][]{{"11:00", "14:00"}, {"09:00", "10:00"}, {"07:00", "13:00"}}) {
            mockMvc.perform(post("/api/v1/schedules")
                            .header(HttpHeaders.AUTHORIZATION, adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "doctorId": %d,
                                      "mode": "SINGLE",
                                      "workDate": "%s",
                                      "startTime": "%s",
                                      "endTime": "%s",
                                      "slotDurationMinutes": 30,
                                      "maxPatientsPerSlot": 1
                                    }
                                    """.formatted(doctor.getId(), targetDate, overlap[0], overlap[1])))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errorCode").value("SCHEDULE_OVERLAP"));
        }

        // 3. Ca liền kề 12:00-14:00 không chồng chéo -> 201 Created (4 slot)
        MvcResult adjacent = mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "mode": "SINGLE",
                                  "workDate": "%s",
                                  "startTime": "12:00",
                                  "endTime": "14:00",
                                  "slotDurationMinutes": 30,
                                  "maxPatientsPerSlot": 1
                                }
                                """.formatted(doctor.getId(), targetDate)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalGeneratedSlots").value(4))
                .andReturn();
        createdScheduleIds.add(objectMapper.readTree(adjacent.getResponse().getContentAsString()).get("schedules").get(0).get("id").asLong());

        // 4. Public /doctors/{id}/slots thấy đủ 12 slot -> khóa thủ công slot đầu tiên -> giảm còn 11 -> mở lại -> đủ 12
        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", targetDate.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(12)));

        mockMvc.perform(patch("/api/v1/schedules/{scheduleId}/slots/{slotId}/status", morningScheduleId, firstSlotId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"BLOCKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", targetDate.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(11)))
                .andExpect(jsonPath("$[*].id", not(hasItem(firstSlotId.intValue()))));

        mockMvc.perform(patch("/api/v1/schedules/{scheduleId}/slots/{slotId}/status", morningScheduleId, firstSlotId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"AVAILABLE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AVAILABLE"));

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", targetDate.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(12)));
    }

    @Test
    @DisplayName("TC-06 (SCH + Leave): Nghỉ đột xuất buổi chiều chỉ khóa slot chiều, bảo toàn ca sáng, thông báo BR-13 & chặn mở lại slot")
    void tc06_emergencyLeaveAfternoon_preservesMorningShift_notifiesBr13_andBlocksScheduleReopen() throws Exception {
        Doctor doctor = createTestDoctor("T16TC06");
        String adminToken = bearerTokenFor("admin@clinic.local");
        LocalDate targetDate = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(3);

        // 1. Tạo cả ca sáng (08:00-10:00 -> 4 slot) và ca chiều (13:30-17:30 -> 8 slot)
        MvcResult morningRes = mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "mode": "SINGLE",
                                  "workDate": "%s",
                                  "startTime": "08:00",
                                  "endTime": "10:00",
                                  "slotDurationMinutes": 30,
                                  "maxPatientsPerSlot": 1
                                }
                                """.formatted(doctor.getId(), targetDate)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode morningJson = objectMapper.readTree(morningRes.getResponse().getContentAsString());
        Long morningScheduleId = morningJson.get("schedules").get(0).get("id").asLong();
        createdScheduleIds.add(morningScheduleId);

        MvcResult afternoonRes = mockMvc.perform(post("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "mode": "SINGLE",
                                  "workDate": "%s",
                                  "startTime": "13:30",
                                  "endTime": "17:30",
                                  "slotDurationMinutes": 30,
                                  "maxPatientsPerSlot": 1
                                }
                                """.formatted(doctor.getId(), targetDate)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode afternoonJson = objectMapper.readTree(afternoonRes.getResponse().getContentAsString());
        Long afternoonScheduleId = afternoonJson.get("schedules").get(0).get("id").asLong();
        createdScheduleIds.add(afternoonScheduleId);

        List<TimeSlot> morningSlots = timeSlotRepository.findByScheduleIdOrderByStartTimeAsc(morningScheduleId);
        List<TimeSlot> afternoonSlots = timeSlotRepository.findByScheduleIdOrderByStartTimeAsc(afternoonScheduleId);

        // 2. Đặt 1 lịch CONFIRMED buổi sáng + 2 lịch CONFIRMED buổi chiều
        Patient morningPatient = createTestPatient("T16MORN");
        Patient afternoonPatient1 = createTestPatient("T16AFT1");
        Patient afternoonPatient2 = createTestPatient("T16AFT2");

        Appointment morningApt = createAppointment("APT-T16-M01", morningPatient, doctor, morningSlots.get(0), AppointmentStatus.CONFIRMED);
        Appointment afternoonApt1 = createAppointment("APT-T16-A01", afternoonPatient1, doctor, afternoonSlots.get(0), AppointmentStatus.CONFIRMED);
        Appointment afternoonApt2 = createAppointment("APT-T16-A02", afternoonPatient2, doctor, afternoonSlots.get(1), AppointmentStatus.CONFIRMED);

        // 3. Admin tạo nghỉ đột xuất buổi chiều 13:30-17:30 (TC-06)
        MvcResult leaveRes = mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "leaveType": "EMERGENCY",
                                  "startDateTime": "%s",
                                  "endDateTime": "%s",
                                  "reason": "Bác sĩ có ca mổ cấp cứu đột xuất vào buổi chiều"
                                }
                                """.formatted(
                                doctor.getId(),
                                LocalDateTime.of(targetDate, LocalTime.of(13, 30)),
                                LocalDateTime.of(targetDate, LocalTime.of(17, 30))
                        )))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.blockedSlotCount").value(8))
                .andExpect(jsonPath("$.affectedAppointmentCount").value(2))
                .andReturn();
        createdLeaveIds.add(objectMapper.readTree(leaveRes.getResponse().getContentAsString()).get("id").asLong());

        // 4. Kiểm chứng: ca sáng còn nguyên (3 slot trống hiển thị ở Public), ca chiều 8/8 BLOCKED
        assertThat(timeSlotRepository.findByScheduleIdOrderByStartTimeAsc(afternoonScheduleId))
                .allMatch(s -> s.getStatus() == TimeSlotStatus.BLOCKED);
        assertThat(timeSlotRepository.findById(morningSlots.get(1).getId()).orElseThrow().getStatus())
                .isEqualTo(TimeSlotStatus.AVAILABLE);

        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", targetDate.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        // 5. Kiểm chứng requires_reschedule & thông báo BR-13
        assertThat(appointmentRepository.findById(morningApt.getId()).orElseThrow().getRequiresReschedule()).isFalse();
        assertThat(appointmentRepository.findById(afternoonApt1.getId()).orElseThrow().getRequiresReschedule()).isTrue();
        assertThat(appointmentRepository.findById(afternoonApt2.getId()).orElseThrow().getRequiresReschedule()).isTrue();

        List<Notification> patientNotifs = notificationRepository.findByTypeAndAppointmentIdIn(
                LeaveNotificationService.TYPE_DOCTOR_LEAVE_AFFECTED,
                List.of(afternoonApt1.getId(), afternoonApt2.getId())
        );
        assertThat(patientNotifs).hasSize(2);

        List<Notification> morningNotifs = notificationRepository.findByAppointmentIdIn(List.of(morningApt.getId()));
        assertThat(morningNotifs).isEmpty();

        // 6. Tương tác chéo SCH <-> Leave: không thể mở khóa thủ công slot chiều bị khóa do lịch nghỉ đã duyệt
        Long emptyAfternoonSlotId = afternoonSlots.get(5).getId();
        mockMvc.perform(patch("/api/v1/schedules/{scheduleId}/slots/{slotId}/status", afternoonScheduleId, emptyAfternoonSlotId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"AVAILABLE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("OVERLAPS_APPROVED_LEAVE"));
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
                .phone("0916000001")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(doctorUser.getId());

        Doctor doctor = doctorRepository.save(Doctor.builder()
                .user(doctorUser)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("CCHN-" + suffix)
                .yearsOfExperience(9)
                .consultationFee(BigDecimal.valueOf(280000))
                .roomNumber("P.305")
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
                .phone("0986000001")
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
                .symptoms("Triệu chứng kiểm thử T16")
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
