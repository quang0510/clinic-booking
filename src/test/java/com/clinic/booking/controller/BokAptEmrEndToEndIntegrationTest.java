package com.clinic.booking.controller;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.MedicalRecord;
import com.clinic.booking.entity.Notification;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Prescription;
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
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.NotificationRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.PrescriptionRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
import com.clinic.booking.service.AppointmentNotificationService;
import com.clinic.booking.service.AppointmentService;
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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T24 (F07/F08/F09): Kiểm thử tích hợp End-to-End xuyên phân hệ BOK -> APT -> EMR,
 * bao phủ đầy đủ các kịch bản mẫu TC-07, TC-09, TC-10, TC-11, TC-12, TC-13, TC-14 theo SRS mục 10.2
 * (TC-08 đa luồng double-booking được phủ chuyên sâu tại AppointmentConcurrencyIntegrationTest).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class BokAptEmrEndToEndIntegrationTest {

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
    private DoctorLeaveRepository doctorLeaveRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private MedicalRecordRepository medicalRecordRepository;

    @Autowired
    private PrescriptionRepository prescriptionRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private final List<Long> createdAppointmentIds = new ArrayList<>();
    private final List<Long> createdLeaveIds = new ArrayList<>();
    private final List<Long> createdSlotIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();
    private final List<Long> createdDoctorIds = new ArrayList<>();
    private final List<Long> createdPatientIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long scheduleId : createdScheduleIds) {
            jdbcTemplate.update(
                    "DELETE FROM prescriptions WHERE medical_record_id IN (SELECT id FROM medical_records WHERE appointment_id IN (SELECT id FROM appointments WHERE time_slot_id IN (SELECT id FROM time_slots WHERE schedule_id = ?)))",
                    scheduleId
            );
            jdbcTemplate.update(
                    "DELETE FROM medical_records WHERE appointment_id IN (SELECT id FROM appointments WHERE time_slot_id IN (SELECT id FROM time_slots WHERE schedule_id = ?))",
                    scheduleId
            );
            jdbcTemplate.update(
                    "DELETE FROM notifications WHERE appointment_id IN (SELECT id FROM appointments WHERE time_slot_id IN (SELECT id FROM time_slots WHERE schedule_id = ?))",
                    scheduleId
            );
            jdbcTemplate.update(
                    "DELETE FROM appointments WHERE time_slot_id IN (SELECT id FROM time_slots WHERE schedule_id = ?)",
                    scheduleId
            );
        }
        for (Long aptId : createdAppointmentIds) {
            jdbcTemplate.update(
                    "DELETE FROM prescriptions WHERE medical_record_id IN (SELECT id FROM medical_records WHERE appointment_id = ?)",
                    aptId
            );
            jdbcTemplate.update("DELETE FROM medical_records WHERE appointment_id = ?", aptId);
            jdbcTemplate.update("DELETE FROM notifications WHERE appointment_id = ?", aptId);
            jdbcTemplate.update("DELETE FROM appointments WHERE id = ?", aptId);
        }
        for (Long leaveId : createdLeaveIds) {
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE target_entity = 'doctor_leaves' AND target_id = ?", String.valueOf(leaveId));
            doctorLeaveRepository.deleteById(leaveId);
        }
        for (Long slotId : createdSlotIds) {
            jdbcTemplate.update("DELETE FROM time_slots WHERE id = ?", slotId);
        }
        for (Long scheduleId : createdScheduleIds) {
            jdbcTemplate.update("DELETE FROM time_slots WHERE schedule_id = ?", scheduleId);
            jdbcTemplate.update("DELETE FROM doctor_schedules WHERE id = ?", scheduleId);
        }
        for (Long doctorId : createdDoctorIds) {
            jdbcTemplate.update("DELETE FROM doctors WHERE id = ?", doctorId);
        }
        for (Long patientId : createdPatientIds) {
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE target_entity = 'PATIENT' AND target_id = ?", String.valueOf(patientId));
            jdbcTemplate.update("DELETE FROM patients WHERE id = ?", patientId);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdAppointmentIds.clear();
        createdLeaveIds.clear();
        createdSlotIds.clear();
        createdScheduleIds.clear();
        createdDoctorIds.clear();
        createdPatientIds.clear();
        createdUserIds.clear();
    }

    @Test
    @DisplayName("TC-07 (FR-BOK-01 & FR-BOK-02): Đặt lịch thành công ẩn slot khỏi Public Directory, hiện UPCOMING với cờ hành động đúng & gửi thông báo")
    void tc07_bookingEndToEnd_hidesSlotFromPublicAndListsInUpcoming() throws Exception {
        Patient patient = createPatientWithUser("tc07-pat");
        Doctor doctor = createActiveDoctor("tc07-doc", activeSpecialty());
        LocalDate tomorrow = LocalDate.now(clinicClock).plusDays(1);
        TimeSlot slot1 = createSlot(doctor, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 0, TimeSlotStatus.AVAILABLE);
        TimeSlot slot2 = createSlot(doctor, tomorrow, LocalTime.of(9, 30), LocalTime.of(10, 0), 1, 0, TimeSlotStatus.AVAILABLE);

        // 1. Public slots hiển thị cả 2 slot
        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].id", hasItem(slot1.getId().intValue())));

        String ptToken = bearer(patient.getUser());

        // 2. Đặt slot1 -> 201 Created, APT-..., PENDING
        MvcResult bookRes = mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, ptToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "doctorId", doctor.getId(),
                                "timeSlotId", slot1.getId(),
                                "symptoms", "Đau âm ỉ vùng thượng vị 3 ngày"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointmentCode", containsString("APT-")))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.canCancel").value(true))
                .andExpect(jsonPath("$.canReschedule").value(true))
                .andReturn();
        Long aptId = objectMapper.readTree(bookRes.getResponse().getContentAsString()).get("id").asLong();
        createdAppointmentIds.add(aptId);

        // 3. Public slots lập tức ẩn slot1 đã FULL, chỉ còn slot2
        mockMvc.perform(get("/api/v1/doctors/{id}/slots", doctor.getId())
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(slot2.getId()))
                .andExpect(jsonPath("$[*].id", not(hasItem(slot1.getId().intValue()))));

        // 4. Tab UPCOMING của bệnh nhân hiển thị đúng lịch vừa đặt
        mockMvc.perform(get("/api/v1/appointments")
                        .param("tab", "UPCOMING")
                        .header(HttpHeaders.AUTHORIZATION, ptToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(aptId))
                .andExpect(jsonPath("$.content[0].canCancel").value(true))
                .andExpect(jsonPath("$.content[0].canReschedule").value(true));

        assertThat(notificationRepository.findByAppointmentIdIn(List.of(aptId)))
                .anyMatch(n -> AppointmentNotificationService.TYPE_APPOINTMENT_CREATED.equals(n.getType()));
    }

    @Test
    @DisplayName("TC-09 (FR-BOK-03, BR-11): Bệnh nhân bị chặn hủy < 4h (400), Lễ tân hủy giải phóng slot để đặt lại ngay; miễn trừ < 4h khi requiresReschedule=true")
    void tc09_cancelNearAppointment_blockedForPatient_receptionistFreesSlotForRebooking_andEmergencyExemption() throws Exception {
        Patient patient1 = createPatientWithUser("tc09-pat1");
        Patient walkInPatient = createWalkInPatient("tc09-walkin");
        User receptionist = createUser("tc09-rc", Role.RECEPTIONIST);
        Doctor doctor = createActiveDoctor("tc09-doc", activeSpecialty());

        LocalDateTime inTwoHours = LocalDateTime.now(clinicClock).plusHours(2).truncatedTo(ChronoUnit.MINUTES);
        TimeSlot nearSlot = createSlot(doctor, inTwoHours.toLocalDate(), inTwoHours.toLocalTime(),
                inTwoHours.toLocalTime().plusMinutes(30), 1, 1, TimeSlotStatus.FULL);
        Appointment apt = createAppointment(patient1, doctor, nearSlot, AppointmentStatus.CONFIRMED, 0, false);

        String ptToken = bearer(patient1.getUser());
        String rcToken = bearer(receptionist);

        // 1. Bệnh nhân thấy canCancel=false và bị chặn 400 CANCEL_DEADLINE_EXCEEDED
        mockMvc.perform(get("/api/v1/appointments/{id}", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, ptToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canCancel").value(false))
                .andExpect(jsonPath("$.canReschedule").value(false));

        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, ptToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "Có việc đột xuất cần hủy"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANCEL_DEADLINE_EXCEEDED"));

        // 2. Lễ tân hủy thành công -> slot về AVAILABLE (bookedCount=0)
        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, rcToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "Bệnh nhân báo hủy qua hotline"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        TimeSlot freedSlot = timeSlotRepository.findById(nearSlot.getId()).orElseThrow();
        assertThat(freedSlot.getBookedCount()).isZero();
        assertThat(freedSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);

        // 3. Slot vừa giải phóng đặt lại được ngay cho khách walk-in -> 201 CONFIRMED
        MvcResult rebooked = mockMvc.perform(post("/api/v1/appointments")
                        .header(HttpHeaders.AUTHORIZATION, rcToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "patientId", walkInPatient.getId(),
                                "doctorId", doctor.getId(),
                                "timeSlotId", nearSlot.getId(),
                                "symptoms", "Khách vãng lai nhận chỗ vừa hủy"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn();
        createdAppointmentIds.add(objectMapper.readTree(rebooked.getResponse().getContentAsString()).get("id").asLong());

        // 4. Miễn trừ < 4h cho bệnh nhân khi bác sĩ nghỉ đột xuất (requiresReschedule=true)
        LocalDateTime inOneHour = LocalDateTime.now(clinicClock).plusHours(1).truncatedTo(ChronoUnit.MINUTES);
        TimeSlot blockedSlot = createSlot(doctor, inOneHour.toLocalDate(), inOneHour.toLocalTime(),
                inOneHour.toLocalTime().plusMinutes(30), 1, 1, TimeSlotStatus.BLOCKED);
        Appointment exemptApt = createAppointment(patient1, doctor, blockedSlot, AppointmentStatus.CONFIRMED, 0, true);

        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", exemptApt.getId())
                        .header(HttpHeaders.AUTHORIZATION, ptToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "Hủy vì bác sĩ nghỉ đột xuất"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.requiresReschedule").value(false));

        TimeSlot reloadedBlocked = timeSlotRepository.findById(blockedSlot.getId()).orElseThrow();
        assertThat(reloadedBlocked.getBookedCount()).isZero();
        assertThat(reloadedBlocked.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
    }

    @Test
    @DisplayName("TC-10 (FR-SCH-02 <-> FR-BOK-04 A1 & BR-12): Nghỉ đột xuất bật requiresReschedule -> thất bại khi đổi sang slot FULL (rollback) & thành công khi đổi sang BS khác cùng chuyên khoa dù đã đổi 2 lần")
    void tc10_emergencyLeaveExemptionAndRollbackOnFullTargetEndToEnd() throws Exception {
        Specialty specialty = activeSpecialty();
        Doctor doctorA = createActiveDoctor("tc10-docA", specialty);
        Doctor doctorB = createActiveDoctor("tc10-docB", specialty);
        Patient patient = createPatientWithUser("tc10-pat");
        User admin = createUser("tc10-admin", Role.ADMIN);

        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(2);
        TimeSlot docASlot = createSlot(doctorA, targetDate, LocalTime.of(14, 0), LocalTime.of(14, 30), 1, 1, TimeSlotStatus.FULL);
        TimeSlot docBFullSlot = createSlot(doctorB, targetDate, LocalTime.of(15, 0), LocalTime.of(15, 30), 1, 1, TimeSlotStatus.FULL);
        TimeSlot docBFreeSlot = createSlot(doctorB, targetDate, LocalTime.of(16, 0), LocalTime.of(16, 30), 1, 0, TimeSlotStatus.AVAILABLE);

        // Bệnh nhân đã chạm giới hạn 2 lần đổi trước đó
        Appointment apt = createAppointment(patient, doctorA, docASlot, AppointmentStatus.CONFIRMED, 2, false);

        // 1. Admin duyệt nghỉ đột xuất chiều cho BS A -> khóa slot & gắn requiresReschedule=true
        MvcResult leaveRes = mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "leaveType": "EMERGENCY",
                                  "startDateTime": "%s",
                                  "endDateTime": "%s",
                                  "reason": "Bác sĩ có lịch hội chẩn cấp cứu buổi chiều"
                                }
                                """.formatted(
                                doctorA.getId(),
                                LocalDateTime.of(targetDate, LocalTime.of(13, 30)),
                                LocalDateTime.of(targetDate, LocalTime.of(17, 30))
                        )))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.affectedAppointmentCount").value(1))
                .andReturn();
        createdLeaveIds.add(objectMapper.readTree(leaveRes.getResponse().getContentAsString()).get("id").asLong());

        assertThat(appointmentRepository.findById(apt.getId()).orElseThrow().getRequiresReschedule()).isTrue();
        assertThat(timeSlotRepository.findById(docASlot.getId()).orElseThrow().getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);

        String ptToken = bearer(patient.getUser());

        // 2. TC-10: Đổi sang slot đã FULL -> 409 SLOT_ALREADY_FULL, rollback giữ nguyên slot cũ & requiresReschedule=true
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, ptToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newTimeSlotId", docBFullSlot.getId()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SLOT_ALREADY_FULL"));

        Appointment afterRollback = appointmentRepository.findWithDetailsById(apt.getId()).orElseThrow();
        assertThat(afterRollback.getTimeSlot().getId()).isEqualTo(docASlot.getId());
        assertThat(afterRollback.getRequiresReschedule()).isTrue();
        assertThat(afterRollback.getRescheduleCount()).isEqualTo(2);
        assertThat(timeSlotRepository.findById(docASlot.getId()).orElseThrow().getBookedCount()).isEqualTo(1);

        // 3. Đổi sang slot trống của BS B (cùng chuyên khoa) -> 200 OK (miễn giới hạn 2 lần, không tăng rescheduleCount, về PENDING do đổi BS)
        mockMvc.perform(patch("/api/v1/appointments/{id}/reschedule", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, ptToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newTimeSlotId", docBFreeSlot.getId(),
                                "reason", "Đổi sang bác sĩ khác do bác sĩ A nghỉ đột xuất"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.doctorId").value(doctorB.getId()))
                .andExpect(jsonPath("$.timeSlotId").value(docBFreeSlot.getId()))
                .andExpect(jsonPath("$.rescheduleCount").value(2))
                .andExpect(jsonPath("$.requiresReschedule").value(false));

        TimeSlot oldSlotAfter = timeSlotRepository.findById(docASlot.getId()).orElseThrow();
        TimeSlot newSlotAfter = timeSlotRepository.findById(docBFreeSlot.getId()).orElseThrow();
        assertThat(oldSlotAfter.getBookedCount()).isZero();
        assertThat(oldSlotAfter.getStatus()).isEqualTo(TimeSlotStatus.BLOCKED);
        assertThat(newSlotAfter.getBookedCount()).isEqualTo(1);
        assertThat(newSlotAfter.getStatus()).isEqualTo(TimeSlotStatus.FULL);
    }

    @Test
    @DisplayName("TC-11 (FR-APT-01..03, FR-EMR-01, BR-14, BR-15): Trọn vòng đời PENDING -> CONFIRMED -> CHECKED_IN -> lưu EMR + 2 thuốc -> COMPLETED & khóa chuyển ngược trạng thái")
    void tc11_fullClinicLifecycleEndToEnd_andBr14TerminalGuards() throws Exception {
        User receptionist = createUser("tc11-rc", Role.RECEPTIONIST);
        Doctor doctor = createActiveDoctor("tc11-doc", activeSpecialty());
        Patient patient = createPatientWithUser("tc11-pat");

        LocalDateTime now = LocalDateTime.now(clinicClock).truncatedTo(ChronoUnit.MINUTES);
        LocalDate today = now.toLocalDate();
        // Khung giờ hôm nay nằm chắc chắn trong cửa sổ check-in hợp lệ [slotStart - 60p, slotStart + 15p] và slotEnd > now
        LocalTime slotStart = now.getHour() < 23 ? now.toLocalTime().plusMinutes(15) : LocalTime.of(23, 25);
        LocalTime slotEnd = slotStart.plusMinutes(30);
        if (!LocalDateTime.of(today, slotEnd).isAfter(now)) {
            slotStart = now.toLocalTime().minusMinutes(5);
            slotEnd = now.toLocalTime().plusMinutes(5);
        }

        TimeSlot todaySlot = createSlot(doctor, today, slotStart, slotEnd, 1, 1, TimeSlotStatus.FULL);
        Appointment apt = createAppointment(patient, doctor, todaySlot, AppointmentStatus.PENDING, 0, false);

        String rcToken = bearer(receptionist);
        String drToken = bearer(doctor.getUser());
        String ptToken = bearer(patient.getUser());

        // 1. RC xác nhận PENDING -> CONFIRMED
        mockMvc.perform(patch("/api/v1/appointments/{id}/confirm", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, rcToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // 2. RC check-in CONFIRMED -> CHECKED_IN (cấp queueNumber=1)
        mockMvc.perform(patch("/api/v1/appointments/{id}/check-in", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, rcToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.queueNumber").value(1));

        // 3. DR bấm Hoàn thành khi chưa lưu EMR -> 400 MEDICAL_RECORD_REQUIRED
        mockMvc.perform(patch("/api/v1/appointments/{id}/complete", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, drToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MEDICAL_RECORD_REQUIRED"));

        // 4. DR tạo bệnh án + 2 đơn thuốc -> 201 Created
        mockMvc.perform(post("/api/v1/appointments/{id}/medical-record", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, drToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "chiefComplaint", "Sốt nhẹ, đau họng và ho 2 ngày",
                                "diagnosis", "Viêm họng cấp",
                                "icd10Code", "J02.9",
                                "followUpDate", today.plusDays(7).toString(),
                                "prescriptions", List.of(
                                        Map.of("medicineName", "Paracetamol 500mg", "dosage", "1 viên", "frequency", "2 lần/ngày", "durationDays", 5),
                                        Map.of("medicineName", "Vitamin C 500mg", "dosage", "1 viên", "frequency", "1 lần/ngày", "durationDays", 7)
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.prescriptions", hasSize(2)));

        // 5. Khi chưa COMPLETED, bệnh nhân chưa xem được bệnh án nháp -> 404
        mockMvc.perform(get("/api/v1/appointments/{id}/medical-record", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, ptToken))
                .andExpect(status().isNotFound());

        // 6. DR hoàn thành buổi khám -> 200 COMPLETED
        mockMvc.perform(patch("/api/v1/appointments/{id}/complete", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, drToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("note", "Hoàn tất khám và hướng dẫn uống thuốc"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.hasMedicalRecord").value(true))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());

        // 7. Sau khi COMPLETED, bệnh nhân xem được bệnh án + 2 thuốc
        mockMvc.perform(get("/api/v1/appointments/{id}/medical-record", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, ptToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosis").value("Viêm họng cấp"))
                .andExpect(jsonPath("$.prescriptions", hasSize(2)));

        // 8. BR-14: Chặn mọi chuyển ngược trạng thái sau COMPLETED (cancel/reschedule/check-in/no-show)
        mockMvc.perform(patch("/api/v1/appointments/{id}/cancel", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, rcToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "Thử hủy sau khi hoàn thành"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATUS_TRANSITION"));

        mockMvc.perform(patch("/api/v1/appointments/{id}/no-show", apt.getId())
                        .header(HttpHeaders.AUTHORIZATION, rcToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    @DisplayName("TC-12 (FR-APT-03 A2, BR-16): Scheduler tự động chuyển NO_SHOW duy nhất lịch CONFIRMED quá 30p, bỏ qua lịch quá 20p, PENDING và lịch requiresReschedule=true")
    void tc12_autoNoShowPrecisionAcrossOverdueAndExemptAppointments() {
        Doctor doctor = createActiveDoctor("tc12-doc", activeSpecialty());
        Patient patient = createPatientWithUser("tc12-pat");
        LocalDateTime now = LocalDateTime.now(clinicClock).truncatedTo(ChronoUnit.MINUTES);

        // 1. CONFIRMED quá 35 phút -> PHẢI chuyển NO_SHOW
        LocalDateTime over35Min = now.minusMinutes(35);
        TimeSlot slotOver35 = createSlot(doctor, over35Min.toLocalDate(), over35Min.toLocalTime(),
                safeEndTime(over35Min.toLocalTime(), 20), 1, 1, TimeSlotStatus.FULL);
        Appointment overdueConfirmed = createAppointment(patient, doctor, slotOver35, AppointmentStatus.CONFIRMED, 0, false);

        // 2. CONFIRMED mới quá 20 phút (chưa đủ 30 phút) -> GIỮ CONFIRMED
        LocalDateTime over20Min = now.minusMinutes(20);
        TimeSlot slotOver20 = createSlot(doctor, over20Min.toLocalDate(), over20Min.toLocalTime(),
                safeEndTime(over20Min.toLocalTime(), 15), 1, 1, TimeSlotStatus.FULL);
        Appointment under30Confirmed = createAppointment(patient, doctor, slotOver20, AppointmentStatus.CONFIRMED, 0, false);

        // 3. CONFIRMED quá 45 phút nhưng requiresReschedule=true (bác sĩ nghỉ) -> GIỮ CONFIRMED
        LocalDateTime over45Min = now.minusMinutes(45);
        TimeSlot slotLeave = createSlot(doctor, over45Min.toLocalDate(), over45Min.toLocalTime(),
                safeEndTime(over45Min.toLocalTime(), 15), 1, 1, TimeSlotStatus.FULL);
        Appointment leaveAffectedConfirmed = createAppointment(patient, doctor, slotLeave, AppointmentStatus.CONFIRMED, 0, true);

        // 4. PENDING quá 45 phút -> GIỮ PENDING
        LocalDateTime over50Min = now.minusMinutes(50);
        TimeSlot slotPending = createSlot(doctor, over50Min.toLocalDate(), over50Min.toLocalTime(),
                safeEndTime(over50Min.toLocalTime(), 15), 1, 1, TimeSlotStatus.FULL);
        Appointment overduePending = createAppointment(patient, doctor, slotPending, AppointmentStatus.PENDING, 0, false);

        List<Long> preExistingConfirmedIds = jdbcTemplate.queryForList(
                "SELECT id FROM appointments WHERE status = 'CONFIRMED'", Long.class
        ).stream().filter(id -> !createdAppointmentIds.contains(id)).toList();

        try {
            int marked = appointmentService.autoMarkNoShowAppointments();
            assertThat(marked).isGreaterThanOrEqualTo(1);

            assertThat(appointmentRepository.findById(overdueConfirmed.getId()).orElseThrow().getStatus())
                    .isEqualTo(AppointmentStatus.NO_SHOW);
            assertThat(appointmentRepository.findById(under30Confirmed.getId()).orElseThrow().getStatus())
                    .isEqualTo(AppointmentStatus.CONFIRMED);
            assertThat(appointmentRepository.findById(leaveAffectedConfirmed.getId()).orElseThrow().getStatus())
                    .isEqualTo(AppointmentStatus.CONFIRMED);
            assertThat(appointmentRepository.findById(overduePending.getId()).orElseThrow().getStatus())
                    .isEqualTo(AppointmentStatus.PENDING);

            assertThat(notificationRepository.findByAppointmentIdIn(List.of(overdueConfirmed.getId())))
                    .anyMatch(n -> AppointmentNotificationService.TYPE_APPOINTMENT_NO_SHOW.equals(n.getType()));
            Integer autoAuditCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM system_audit_logs WHERE action = 'APPOINTMENT_AUTO_NO_SHOW' AND target_id = ?",
                    Integer.class,
                    String.valueOf(overdueConfirmed.getId())
            );
            assertThat(autoAuditCount).isEqualTo(1);
        } finally {
            for (Long seedId : preExistingConfirmedIds) {
                jdbcTemplate.update(
                        "DELETE FROM notifications WHERE appointment_id = ? AND type = ?",
                        seedId, AppointmentNotificationService.TYPE_APPOINTMENT_NO_SHOW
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
    @DisplayName("TC-13 (FR-EMR-01, FR-EMR-02, BR-18): Kiểm tra toàn diện ma trận phân quyền EMR cho 4 vai trò & trạng thái lịch khám của bác sĩ")
    void tc13_emrPrivacyMatrixAcrossFourRolesAndDoctorAppointmentStatuses() throws Exception {
        Specialty specialty = activeSpecialty();
        Doctor doctorCreator = createActiveDoctor("tc13-dr1", specialty);
        Doctor doctorWithConfirmed = createActiveDoctor("tc13-dr2", specialty);
        Doctor doctorWithOnlyCancelled = createActiveDoctor("tc13-dr3", specialty);
        Doctor doctorUnrelated = createActiveDoctor("tc13-dr4", specialty);
        User receptionist = createUser("tc13-rc", Role.RECEPTIONIST);
        User admin = createUser("tc13-admin", Role.ADMIN);

        Patient patientX = createPatientWithUser("tc13-patX");
        Patient patientY = createPatientWithUser("tc13-patY");

        LocalDate yesterday = LocalDate.now(clinicClock).minusDays(1);
        LocalDate tomorrow = LocalDate.now(clinicClock).plusDays(1);

        TimeSlot slot1 = createSlot(doctorCreator, yesterday, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment completedApt = createAppointment(patientX, doctorCreator, slot1, AppointmentStatus.COMPLETED, 0, false);
        completedApt.setCompletedAt(LocalDateTime.now(clinicClock).minusHours(2));
        appointmentRepository.saveAndFlush(completedApt);

        // BS 2 có lịch CONFIRMED ngày mai với patientX -> ĐƯỢC xem lịch sử EMR của patientX (BR-18)
        TimeSlot slot2 = createSlot(doctorWithConfirmed, tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 1, TimeSlotStatus.FULL);
        createAppointment(patientX, doctorWithConfirmed, slot2, AppointmentStatus.CONFIRMED, 0, false);

        // BS 3 chỉ có lịch CANCELLED với patientX -> KHÔNG được xem EMR của patientX (BR-18)
        TimeSlot slot3 = createSlot(doctorWithOnlyCancelled, tomorrow, LocalTime.of(10, 0), LocalTime.of(10, 30), 1, 0, TimeSlotStatus.AVAILABLE);
        createAppointment(patientX, doctorWithOnlyCancelled, slot3, AppointmentStatus.CANCELLED, 0, false);

        // BS 1 tạo bệnh án + 2 thuốc
        mockMvc.perform(post("/api/v1/appointments/{id}/medical-record", completedApt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(doctorCreator.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "chiefComplaint", "Đau ngực nhẹ khi gắng sức",
                                "diagnosis", "Theo dõi tăng huyết áp độ 1",
                                "prescriptions", List.of(
                                        Map.of("medicineName", "Amlodipine 5mg", "dosage", "1 viên", "frequency", "1 lần/ngày", "durationDays", 30),
                                        Map.of("medicineName", "Aspirin 81mg", "dosage", "1 viên", "frequency", "1 lần/ngày", "durationDays", 30)
                                )
                        ))))
                .andExpect(status().isCreated());

        // 1. Chính bệnh nhân X và BS 2 (có lịch CONFIRMED) -> 200 OK
        mockMvc.perform(get("/api/v1/patients/me/medical-records")
                        .header(HttpHeaders.AUTHORIZATION, bearer(patientX.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(doctorWithConfirmed.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].prescriptions", hasSize(2)));

        // 2. Lễ tân, Admin, Bệnh nhân Y, BS 3 (chỉ có CANCELLED), BS 4 (không liên quan) -> đều 403 Forbidden
        for (User forbiddenActor : List.of(receptionist, admin, patientY.getUser(), doctorWithOnlyCancelled.getUser(), doctorUnrelated.getUser())) {
            mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                            .header(HttpHeaders.AUTHORIZATION, bearer(forbiddenActor)))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/v1/appointments/{appointmentId}/medical-record", completedApt.getId())
                            .header(HttpHeaders.AUTHORIZATION, bearer(forbiddenActor)))
                    .andExpect(status().isForbidden());
        }

        // 3. Lễ tân xem Appointment detail vẫn KHÔNG lộ allergies/bloodType/chronicConditions (BR-18)
        mockMvc.perform(get("/api/v1/appointments/{id}", completedApt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(receptionist)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patient.allergies").doesNotExist())
                .andExpect(jsonPath("$.patient.bloodType").doesNotExist())
                .andExpect(jsonPath("$.patient.chronicConditions").doesNotExist());
    }

    @Test
    @DisplayName("TC-14 (FR-EMR-01, BR-17): Sửa bệnh án trong 24h thành công; sau 26h khóa PUT (403), thêm nhiều Addendum nối tiếp không làm hỏng chẩn đoán/đơn thuốc gốc")
    void tc14_emr24HourLockBoundaryAndMultiAddendumImmutability() throws Exception {
        Doctor doctor = createActiveDoctor("tc14-doc", activeSpecialty());
        Patient patient = createPatientWithUser("tc14-pat");
        LocalDateTime now = LocalDateTime.now(clinicClock);

        // Ca 1: Hoàn thành 23 giờ trước -> PUT được phép
        LocalDate d1 = now.minusHours(23).toLocalDate();
        TimeSlot slot1 = createSlot(doctor, d1, LocalTime.of(8, 0), LocalTime.of(8, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment aptWithin24h = createAppointment(patient, doctor, slot1, AppointmentStatus.COMPLETED, 0, false);
        aptWithin24h.setCompletedAt(now.minusHours(23));
        appointmentRepository.saveAndFlush(aptWithin24h);

        MedicalRecord recWithin24h = medicalRecordRepository.saveAndFlush(MedicalRecord.builder()
                .appointment(aptWithin24h).patient(patient).doctor(doctor).visitDate(d1)
                .chiefComplaint("Ho khan 2 ngày").diagnosis("Viêm họng nhẹ")
                .createdAt(now.minusHours(23)).updatedAt(now.minusHours(23)).build());

        // Ca 2: Hoàn thành 26 giờ trước -> PUT bị khóa 403, chỉ cho PATCH addendum
        LocalDate d2 = now.minusHours(26).toLocalDate();
        TimeSlot slot2 = createSlot(doctor, d2, LocalTime.of(10, 0), LocalTime.of(10, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment aptOver24h = createAppointment(patient, doctor, slot2, AppointmentStatus.COMPLETED, 0, false);
        aptOver24h.setCompletedAt(now.minusHours(26));
        appointmentRepository.saveAndFlush(aptOver24h);

        MedicalRecord recOver24h = medicalRecordRepository.saveAndFlush(MedicalRecord.builder()
                .appointment(aptOver24h).patient(patient).doctor(doctor).visitDate(d2)
                .chiefComplaint("Đau thượng vị kéo dài").diagnosis("Viêm dạ dày cấp")
                .createdAt(now.minusHours(26)).updatedAt(now.minusHours(26)).build());
        prescriptionRepository.saveAndFlush(Prescription.builder()
                .medicalRecord(recOver24h).medicineName("Omeprazole 20mg")
                .dosage("1 viên").frequency("1 lần/ngày").durationDays(14).build());

        String drToken = bearer(doctor.getUser());
        String ptToken = bearer(patient.getUser());

        // 1. Ca 23h -> PUT thành công
        mockMvc.perform(put("/api/v1/appointments/{id}/medical-record", aptWithin24h.getId())
                        .header(HttpHeaders.AUTHORIZATION, drToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "chiefComplaint", "Ho khan kèm đau rát họng",
                                "diagnosis", "Viêm họng cấp cập nhật trong 24h",
                                "prescriptions", List.of()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosis").value("Viêm họng cấp cập nhật trong 24h"))
                .andExpect(jsonPath("$.isLockedAfter24h").value(false));
        assertThat(medicalRecordRepository.findById(recWithin24h.getId()).orElseThrow().getDiagnosis())
                .isEqualTo("Viêm họng cấp cập nhật trong 24h");

        // 2. Ca 26h -> PUT bị từ chối 403 MEDICAL_RECORD_LOCKED_AFTER_24H
        mockMvc.perform(put("/api/v1/appointments/{id}/medical-record", aptOver24h.getId())
                        .header(HttpHeaders.AUTHORIZATION, drToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "chiefComplaint", "Thử ghi đè triệu chứng",
                                "diagnosis", "Thử ghi đè chẩn đoán gốc",
                                "prescriptions", List.of()
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("MEDICAL_RECORD_LOCKED_AFTER_24H"));

        // 3. Thêm 2 lần Addendum nối tiếp nhau -> giữ nguyên diagnosis & prescription gốc
        mockMvc.perform(patch("/api/v1/appointments/{id}/medical-record/addendum", aptOver24h.getId())
                        .header(HttpHeaders.AUTHORIZATION, drToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "addendumNotes", "Bổ sung lần 1: Kết quả test HP dương tính."
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isLockedAfter24h").value(true));

        mockMvc.perform(patch("/api/v1/appointments/{id}/medical-record/addendum", aptOver24h.getId())
                        .header(HttpHeaders.AUTHORIZATION, drToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "addendumNotes", "Bổ sung lần 2: Hẹn bệnh nhân tái khám sau 14 ngày."
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosis").value("Viêm dạ dày cấp"))
                .andExpect(jsonPath("$.prescriptions", hasSize(1)))
                .andExpect(jsonPath("$.addendumNotes", containsString("Bổ sung lần 1: Kết quả test HP dương tính.")))
                .andExpect(jsonPath("$.addendumNotes", containsString("Bổ sung lần 2: Hẹn bệnh nhân tái khám sau 14 ngày.")));

        // 4. Bệnh nhân đọc lại thấy đủ cả 2 ghi chú bổ sung & chẩn đoán gốc không đổi
        MvcResult ptView = mockMvc.perform(get("/api/v1/appointments/{id}/medical-record", aptOver24h.getId())
                        .header(HttpHeaders.AUTHORIZATION, ptToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosis").value("Viêm dạ dày cấp"))
                .andExpect(jsonPath("$.isLockedAfter24h").value(true))
                .andReturn();
        String addendumText = objectMapper.readTree(ptView.getResponse().getContentAsString()).get("addendumNotes").asText();
        assertThat(addendumText.indexOf("Bổ sung lần 1")).isLessThan(addendumText.indexOf("Bổ sung lần 2"));
    }

    // ==================== HELPERS ====================

    private LocalTime safeEndTime(LocalTime start, int minutes) {
        LocalTime candidate = start.plusMinutes(minutes);
        return candidate.isAfter(start) ? candidate : LocalTime.of(23, 59);
    }

    private Specialty activeSpecialty() {
        return specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateAccessToken(user);
    }

    private User createUser(String prefix, Role role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.saveAndFlush(User.builder()
                .email(prefix + "-" + suffix + "@clinic.local")
                .passwordHash(passwordEncoder.encode("Clinic@12345"))
                .fullName("User " + prefix)
                .phone("09" + String.format("%08d", Math.abs(suffix.hashCode()) % 100_000_000))
                .role(role)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(0)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    private Patient createPatientWithUser(String prefix) {
        User user = createUser(prefix, Role.PATIENT);
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Patient patient = patientRepository.saveAndFlush(Patient.builder()
                .user(user)
                .patientCode("PAT-E2E-" + suffix)
                .fullName("Bệnh nhân " + prefix)
                .phone(user.getPhone())
                .bloodType("A+")
                .allergies("Dị ứng Penicillin")
                .chronicConditions("Viêm dạ dày mạn")
                .dateOfBirth(LocalDate.of(1992, 4, 20))
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Patient createWalkInPatient(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Patient patient = patientRepository.saveAndFlush(Patient.builder()
                .user(null)
                .patientCode("PAT-WI-" + suffix)
                .fullName("Khách WalkIn " + prefix)
                .phone("0977123456")
                .dateOfBirth(LocalDate.of(1988, 2, 10))
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Doctor createActiveDoctor(String prefix, Specialty specialty) {
        User user = createUser(prefix, Role.DOCTOR);
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Doctor doctor = doctorRepository.saveAndFlush(Doctor.builder()
                .user(user)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("LIC-E2E-" + suffix)
                .yearsOfExperience(11)
                .consultationFee(new BigDecimal("280000"))
                .roomNumber("P.308")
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
        DoctorSchedule schedule = doctorScheduleRepository.saveAndFlush(DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(date)
                .startTime(start)
                .endTime(end)
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(maxPatients)
                .build());
        createdScheduleIds.add(schedule.getId());

        TimeSlot slot = timeSlotRepository.saveAndFlush(TimeSlot.builder()
                .schedule(schedule)
                .doctor(doctor)
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .maxPatients(maxPatients)
                .bookedCount(bookedCount)
                .status(status)
                .version(0L)
                .build());
        createdSlotIds.add(slot.getId());
        return slot;
    }

    private Appointment createAppointment(
            Patient patient,
            Doctor doctor,
            TimeSlot slot,
            AppointmentStatus status,
            int rescheduleCount,
            boolean requiresReschedule
    ) {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Appointment apt = appointmentRepository.saveAndFlush(Appointment.builder()
                .appointmentCode("APT-E2E-" + suffix)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Triệu chứng E2E T24")
                .rescheduleCount(rescheduleCount)
                .requiresReschedule(requiresReschedule)
                .build());
        createdAppointmentIds.add(apt.getId());
        return apt;
    }
}
