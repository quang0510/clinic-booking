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
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.NotificationRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Task T24 (F07/F08/F09): Bộ kiểm thử đa luồng chuyên sâu (Multi-thread Concurrency & Race-Condition Suite)
 * kiểm chứng 0 double-booking (TC-08, BR-09), tuần tự hóa BR-10, atomic rollback đổi lịch (TC-10, BR-12),
 * không deadlock khi hoán đổi 2 chiều, xung đột trạng thái confirm/reject (FR-APT-01 E1),
 * cấp số thứ tự check-in không trùng (FR-APT-02) và chống tạo trùng EMR 1-1 (FR-EMR-01).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AppointmentConcurrencyIntegrationTest {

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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private final List<Long> createdAppointmentIds = new ArrayList<>();
    private final List<Long> createdSlotIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();
    private final List<Long> createdDoctorIds = new ArrayList<>();
    private final List<Long> createdPatientIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    private record HttpOutcome(int status, String body) {
        String errorCode(ObjectMapper mapper) throws Exception {
            if (body == null || body.isBlank()) {
                return null;
            }
            JsonNode node = mapper.readTree(body);
            return node.hasNonNull("errorCode") ? node.get("errorCode").asText() : null;
        }
    }

    @AfterEach
    void cleanup() {
        for (Long slotId : createdSlotIds) {
            jdbcTemplate.update(
                    "DELETE FROM prescriptions WHERE medical_record_id IN (SELECT id FROM medical_records WHERE appointment_id IN (SELECT id FROM appointments WHERE time_slot_id = ?))",
                    slotId
            );
            jdbcTemplate.update(
                    "DELETE FROM medical_records WHERE appointment_id IN (SELECT id FROM appointments WHERE time_slot_id = ?)",
                    slotId
            );
            jdbcTemplate.update(
                    "DELETE FROM notifications WHERE appointment_id IN (SELECT id FROM appointments WHERE time_slot_id = ?)",
                    slotId
            );
            jdbcTemplate.update("DELETE FROM appointments WHERE time_slot_id = ?", slotId);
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
    @DisplayName("TC-08 [BR-09]: 5 luồng (5 bệnh nhân khác nhau) đặt đồng thời 1 slot max_patients=1 -> đúng 1 201 Created, 4 409 SLOT_ALREADY_FULL, booked_count=1, FULL")
    void tc08_fiveConcurrentPatientsRaceForSingleCapacitySlot_onlyOneWinsAndNoDoubleBooking() throws Exception {
        Doctor doctor = createActiveDoctor("t24-tc08-doc");
        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(2);
        TimeSlot contestedSlot = createSingleSlot(doctor, targetDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 1);

        int threads = 5;
        List<Callable<HttpOutcome>> tasks = new ArrayList<>();
        String payload = """
                {
                  "doctorId": %d,
                  "timeSlotId": %d,
                  "symptoms": "Đau đầu kiểm thử đa luồng TC-08"
                }
                """.formatted(doctor.getId(), contestedSlot.getId());

        for (int i = 0; i < threads; i++) {
            Patient patient = createPatientWithUser("t24-tc08-p" + i);
            String token = jwtService.generateAccessToken(patient.getUser());
            tasks.add(() -> performPost("/api/v1/appointments", token, payload));
        }

        List<HttpOutcome> outcomes = runConcurrently(tasks);

        List<HttpOutcome> winners = outcomes.stream().filter(o -> o.status() == 201).toList();
        List<HttpOutcome> conflicts = outcomes.stream().filter(o -> o.status() == 409).toList();

        assertThat(winners).hasSize(1);
        assertThat(conflicts).hasSize(threads - 1);

        JsonNode winnerJson = objectMapper.readTree(winners.get(0).body());
        Long winnerAppointmentId = winnerJson.get("id").asLong();
        assertThat(winnerJson.get("appointmentCode").asText()).startsWith("APT-");
        assertThat(winnerJson.get("status").asText()).isEqualTo("PENDING");

        for (HttpOutcome conflict : conflicts) {
            assertThat(conflict.errorCode(objectMapper)).isEqualTo("SLOT_ALREADY_FULL");
        }

        TimeSlot finalSlot = timeSlotRepository.findById(contestedSlot.getId()).orElseThrow();
        assertThat(finalSlot.getBookedCount()).isEqualTo(1);
        assertThat(finalSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
        assertThat(finalSlot.getVersion()).isGreaterThanOrEqualTo(1L);

        List<Appointment> persisted = appointmentRepository.findByTimeSlotIdsAndStatuses(
                List.of(contestedSlot.getId()),
                List.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED, AppointmentStatus.CHECKED_IN)
        );
        assertThat(persisted).hasSize(1);
        assertThat(persisted.get(0).getId()).isEqualTo(winnerAppointmentId);

        List<Notification> notifs = notificationRepository.findByAppointmentIdIn(List.of(winnerAppointmentId));
        assertThat(notifs).hasSize(1);
    }

    @Test
    @DisplayName("T24 [BR-09]: 5 luồng đặt đồng thời 1 slot max_patients=2 -> đúng 2 201 Created (mã APT khác nhau), 3 409 Conflict, booked_count=2, FULL")
    void br09_fiveConcurrentPatientsRaceForTwoCapacitySlot_exactlyTwoWinWithUniqueCodes() throws Exception {
        Doctor doctor = createActiveDoctor("t24-cap2-doc");
        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(2);
        TimeSlot capacityTwoSlot = createSingleSlot(doctor, targetDate, LocalTime.of(10, 0), LocalTime.of(10, 30), 2);

        String payload = """
                {"doctorId": %d, "timeSlotId": %d, "symptoms": "Khám tổng quát slot 2 người"}
                """.formatted(doctor.getId(), capacityTwoSlot.getId());

        List<Callable<HttpOutcome>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Patient patient = createPatientWithUser("t24-cap2-p" + i);
            String token = jwtService.generateAccessToken(patient.getUser());
            tasks.add(() -> performPost("/api/v1/appointments", token, payload));
        }

        List<HttpOutcome> outcomes = runConcurrently(tasks);

        List<HttpOutcome> winners = outcomes.stream().filter(o -> o.status() == 201).toList();
        List<HttpOutcome> conflicts = outcomes.stream().filter(o -> o.status() == 409).toList();

        assertThat(winners).hasSize(2);
        assertThat(conflicts).hasSize(3);

        Set<String> generatedCodes = new HashSet<>();
        for (HttpOutcome winner : winners) {
            generatedCodes.add(objectMapper.readTree(winner.body()).get("appointmentCode").asText());
        }
        assertThat(generatedCodes).hasSize(2);

        TimeSlot finalSlot = timeSlotRepository.findById(capacityTwoSlot.getId()).orElseThrow();
        assertThat(finalSlot.getBookedCount()).isEqualTo(2);
        assertThat(finalSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
    }

    @Test
    @DisplayName("T24 [BR-10 đa luồng]: 1 bệnh nhân bắn 5 request đặt đồng thời vào 5 slot khác nhau -> đúng 3 201 Created, 2 400 MAX_ACTIVE_APPOINTMENTS_EXCEEDED")
    void br10_samePatientFiveConcurrentBookingsOnDistinctSlots_cappedAtThreeActive() throws Exception {
        Patient patient = createPatientWithUser("t24-br10-cap");
        String token = jwtService.generateAccessToken(patient.getUser());
        Doctor doctor = createActiveDoctor("t24-br10-doc");
        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(3);

        LocalTime[] starts = {
                LocalTime.of(8, 0), LocalTime.of(9, 0), LocalTime.of(10, 0),
                LocalTime.of(14, 0), LocalTime.of(15, 0)
        };
        List<TimeSlot> slots = new ArrayList<>();
        List<Callable<HttpOutcome>> tasks = new ArrayList<>();
        for (LocalTime start : starts) {
            TimeSlot slot = createSingleSlot(doctor, targetDate, start, start.plusMinutes(30), 1);
            slots.add(slot);
            String payload = """
                    {"doctorId": %d, "timeSlotId": %d, "symptoms": "Kiểm tra trần 3 lịch BR-10"}
                    """.formatted(doctor.getId(), slot.getId());
            tasks.add(() -> performPost("/api/v1/appointments", token, payload));
        }

        List<HttpOutcome> outcomes = runConcurrently(tasks);

        List<HttpOutcome> created = outcomes.stream().filter(o -> o.status() == 201).toList();
        List<HttpOutcome> rejected = outcomes.stream().filter(o -> o.status() == 400).toList();

        assertThat(created).hasSize(3);
        assertThat(rejected).hasSize(2);
        for (HttpOutcome r : rejected) {
            assertThat(r.errorCode(objectMapper)).isEqualTo("MAX_ACTIVE_APPOINTMENTS_EXCEEDED");
        }

        long activeCount = appointmentRepository.countByPatientIdAndStatusIn(
                patient.getId(), List.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED)
        );
        assertThat(activeCount).isEqualTo(3L);

        int totalBookedSlots = slots.stream()
                .mapToInt(s -> timeSlotRepository.findById(s.getId()).orElseThrow().getBookedCount())
                .sum();
        assertThat(totalBookedSlots).isEqualTo(3);
    }

    @Test
    @DisplayName("T24 [BR-10 đa luồng]: 1 bệnh nhân đặt đồng thời cùng khung giờ 09:00-09:30 ở 5 bác sĩ khác nhau -> đúng 1 201 Created, 4 400 PATIENT_TIME_CONFLICT")
    void br10_samePatientFiveConcurrentBookingsAtOverlappingTimeAcrossFiveDoctors_onlyOneSucceeds() throws Exception {
        Patient patient = createPatientWithUser("t24-br10-ovl");
        String token = jwtService.generateAccessToken(patient.getUser());
        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(4);

        List<TimeSlot> slots = new ArrayList<>();
        List<Callable<HttpOutcome>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Doctor doc = createActiveDoctor("t24-br10-ovl-doc" + i);
            TimeSlot slot = createSingleSlot(doc, targetDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 1);
            slots.add(slot);
            String payload = """
                    {"doctorId": %d, "timeSlotId": %d, "symptoms": "Kiểm tra chống trùng giờ bệnh nhân"}
                    """.formatted(doc.getId(), slot.getId());
            tasks.add(() -> performPost("/api/v1/appointments", token, payload));
        }

        List<HttpOutcome> outcomes = runConcurrently(tasks);

        List<HttpOutcome> created = outcomes.stream().filter(o -> o.status() == 201).toList();
        List<HttpOutcome> rejected = outcomes.stream().filter(o -> o.status() == 400).toList();

        assertThat(created).hasSize(1);
        assertThat(rejected).hasSize(4);
        for (HttpOutcome r : rejected) {
            assertThat(r.errorCode(objectMapper)).isEqualTo("PATIENT_TIME_CONFLICT");
        }

        int totalBookedSlots = slots.stream()
                .mapToInt(s -> timeSlotRepository.findById(s.getId()).orElseThrow().getBookedCount())
                .sum();
        assertThat(totalBookedSlots).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-10 [BR-12 đa luồng]: 5 bệnh nhân cùng đổi lịch sang 1 targetSlot -> đúng 1 200 OK, 4 409 Conflict và 4 slot cũ được giữ nguyên vẹn")
    void tc10_fiveConcurrentReschedulesToOneTargetSlot_onlyOneWinsAndFourOldSlotsPreservedIntact() throws Exception {
        Doctor doctor = createActiveDoctor("t24-tc10-doc");
        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(5);
        TimeSlot targetSlot = createSingleSlot(doctor, targetDate, LocalTime.of(16, 0), LocalTime.of(16, 30), 1);

        LocalTime[] oldStarts = {
                LocalTime.of(8, 0), LocalTime.of(8, 30), LocalTime.of(9, 0),
                LocalTime.of(9, 30), LocalTime.of(10, 0)
        };
        List<TimeSlot> oldSlots = new ArrayList<>();
        List<Appointment> appointments = new ArrayList<>();
        List<Callable<HttpOutcome>> tasks = new ArrayList<>();
        String payload = objectMapper.writeValueAsString(Map.of("newTimeSlotId", targetSlot.getId()));

        for (int i = 0; i < 5; i++) {
            Patient patient = createPatientWithUser("t24-tc10-p" + i);
            TimeSlot oldSlot = createBookedSlot(doctor, targetDate, oldStarts[i], oldStarts[i].plusMinutes(30), 1, 1, TimeSlotStatus.FULL);
            Appointment apt = createAppointment(patient, doctor, oldSlot, AppointmentStatus.CONFIRMED);
            oldSlots.add(oldSlot);
            appointments.add(apt);

            String token = jwtService.generateAccessToken(patient.getUser());
            Long aptId = apt.getId();
            tasks.add(() -> performPatch("/api/v1/appointments/" + aptId + "/reschedule", token, payload));
        }

        List<HttpOutcome> outcomes = runConcurrently(tasks);

        long okCount = outcomes.stream().filter(o -> o.status() == 200).count();
        long conflictCount = outcomes.stream().filter(o -> o.status() == 409).count();

        assertThat(okCount).isEqualTo(1L);
        assertThat(conflictCount).isEqualTo(4L);

        TimeSlot finalTarget = timeSlotRepository.findById(targetSlot.getId()).orElseThrow();
        assertThat(finalTarget.getBookedCount()).isEqualTo(1);
        assertThat(finalTarget.getStatus()).isEqualTo(TimeSlotStatus.FULL);

        int movedCount = 0;
        int preservedCount = 0;
        for (int i = 0; i < 5; i++) {
            Appointment reloadedApt = appointmentRepository.findWithDetailsById(appointments.get(i).getId()).orElseThrow();
            TimeSlot reloadedOldSlot = timeSlotRepository.findById(oldSlots.get(i).getId()).orElseThrow();
            if (reloadedApt.getTimeSlot().getId().equals(targetSlot.getId())) {
                movedCount++;
                assertThat(reloadedApt.getRescheduleCount()).isEqualTo(1);
                assertThat(reloadedOldSlot.getBookedCount()).isZero();
                assertThat(reloadedOldSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
            } else {
                preservedCount++;
                assertThat(reloadedApt.getTimeSlot().getId()).isEqualTo(oldSlots.get(i).getId());
                assertThat(reloadedApt.getRescheduleCount()).isZero();
                assertThat(reloadedOldSlot.getBookedCount()).isEqualTo(1);
                assertThat(reloadedOldSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
            }
        }
        assertThat(movedCount).isEqualTo(1);
        assertThat(preservedCount).isEqualTo(4);
    }

    @Test
    @DisplayName("T24 [BR-12 chống deadlock]: 2 bệnh nhân đồng thời đổi chéo Slot1 <-> Slot2 hoàn tất không deadlock với booked_count chính xác")
    void br12_bidirectionalConcurrentRescheduleSwap_completesWithoutDeadlock() throws Exception {
        Doctor doctor = createActiveDoctor("t24-swap-doc");
        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(6);

        // maxPatients=2, bookedCount=1 để cả 2 slot đều còn 1 chỗ trống cho phép đổi chéo đồng thời
        TimeSlot slot1 = createBookedSlot(doctor, targetDate, LocalTime.of(9, 0), LocalTime.of(9, 30), 2, 1, TimeSlotStatus.AVAILABLE);
        TimeSlot slot2 = createBookedSlot(doctor, targetDate, LocalTime.of(14, 0), LocalTime.of(14, 30), 2, 1, TimeSlotStatus.AVAILABLE);

        Patient patientA = createPatientWithUser("t24-swap-pa");
        Patient patientB = createPatientWithUser("t24-swap-pb");
        Appointment aptA = createAppointment(patientA, doctor, slot1, AppointmentStatus.CONFIRMED);
        Appointment aptB = createAppointment(patientB, doctor, slot2, AppointmentStatus.CONFIRMED);

        String tokenA = jwtService.generateAccessToken(patientA.getUser());
        String tokenB = jwtService.generateAccessToken(patientB.getUser());
        String payloadToSlot2 = objectMapper.writeValueAsString(Map.of("newTimeSlotId", slot2.getId()));
        String payloadToSlot1 = objectMapper.writeValueAsString(Map.of("newTimeSlotId", slot1.getId()));

        List<HttpOutcome> outcomes = runConcurrently(List.of(
                () -> performPatch("/api/v1/appointments/" + aptA.getId() + "/reschedule", tokenA, payloadToSlot2),
                () -> performPatch("/api/v1/appointments/" + aptB.getId() + "/reschedule", tokenB, payloadToSlot1)
        ));

        assertThat(outcomes).allMatch(o -> o.status() == 200);

        TimeSlot finalSlot1 = timeSlotRepository.findById(slot1.getId()).orElseThrow();
        TimeSlot finalSlot2 = timeSlotRepository.findById(slot2.getId()).orElseThrow();
        assertThat(finalSlot1.getBookedCount()).isEqualTo(1);
        assertThat(finalSlot2.getBookedCount()).isEqualTo(1);

        Appointment finalAptA = appointmentRepository.findWithDetailsById(aptA.getId()).orElseThrow();
        Appointment finalAptB = appointmentRepository.findWithDetailsById(aptB.getId()).orElseThrow();
        assertThat(finalAptA.getTimeSlot().getId()).isEqualTo(slot2.getId());
        assertThat(finalAptB.getTimeSlot().getId()).isEqualTo(slot1.getId());
        assertThat(finalAptA.getRescheduleCount()).isEqualTo(1);
        assertThat(finalAptB.getRescheduleCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("T24 [BR-11 đa luồng]: 2 bệnh nhân trên cùng 1 slot max_patients=2 đồng thời hủy lịch -> cả 2 đều 200 OK, booked_count giảm chính xác 2 -> 0 (AVAILABLE)")
    void br11_twoPatientsConcurrentlyCancelSameCapacityTwoSlot_bothSucceedAndSlotReturnsToZero() throws Exception {
        Doctor doctor = createActiveDoctor("t24-cancel2-doc");
        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(5);
        TimeSlot sharedSlot = createBookedSlot(doctor, targetDate, LocalTime.of(15, 0), LocalTime.of(15, 30), 2, 2, TimeSlotStatus.FULL);

        Patient patientA = createPatientWithUser("t24-cancel2-pa");
        Patient patientB = createPatientWithUser("t24-cancel2-pb");
        Appointment aptA = createAppointment(patientA, doctor, sharedSlot, AppointmentStatus.CONFIRMED);
        Appointment aptB = createAppointment(patientB, doctor, sharedSlot, AppointmentStatus.CONFIRMED);

        String tokenA = jwtService.generateAccessToken(patientA.getUser());
        String tokenB = jwtService.generateAccessToken(patientB.getUser());
        String cancelBody = objectMapper.writeValueAsString(Map.of("cancelReason", "Hủy đồng thời kiểm thử slot 2 chỗ"));

        List<HttpOutcome> outcomes = runConcurrently(List.of(
                () -> performPatch("/api/v1/appointments/" + aptA.getId() + "/cancel", tokenA, cancelBody),
                () -> performPatch("/api/v1/appointments/" + aptB.getId() + "/cancel", tokenB, cancelBody)
        ));

        assertThat(outcomes).allMatch(o -> o.status() == 200);

        TimeSlot finalSlot = timeSlotRepository.findById(sharedSlot.getId()).orElseThrow();
        assertThat(finalSlot.getBookedCount()).isZero();
        assertThat(finalSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
        assertThat(appointmentRepository.findById(aptA.getId()).orElseThrow().getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(appointmentRepository.findById(aptB.getId()).orElseThrow().getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
    }

    @Test
    @DisplayName("T24 [FR-APT-01 E1 đa luồng]: 2 Lễ tân đồng thời Confirm và Reject cùng 1 lịch PENDING -> đúng 1 200 OK, 1 409 Conflict và slot nhất quán")
    void frApt01_concurrentConfirmVsRejectOnSamePendingAppointment_mutuallyExclusiveAndConsistent() throws Exception {
        User rc1 = createUser("t24-race-rc1", Role.RECEPTIONIST);
        User rc2 = createUser("t24-race-rc2", Role.RECEPTIONIST);
        Patient patient = createPatientWithUser("t24-race-pat");
        Doctor doctor = createActiveDoctor("t24-race-doc");
        LocalDate targetDate = LocalDate.now(clinicClock).plusDays(3);

        TimeSlot slot = createBookedSlot(doctor, targetDate, LocalTime.of(11, 0), LocalTime.of(11, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment pendingApt = createAppointment(patient, doctor, slot, AppointmentStatus.PENDING);

        String rc1Token = jwtService.generateAccessToken(rc1);
        String rc2Token = jwtService.generateAccessToken(rc2);
        String rejectBody = objectMapper.writeValueAsString(Map.of("rejectReason", "Chuyên khoa không phù hợp với triệu chứng"));

        List<HttpOutcome> outcomes = runConcurrently(List.of(
                () -> performPatch("/api/v1/appointments/" + pendingApt.getId() + "/confirm", rc1Token, null),
                () -> performPatch("/api/v1/appointments/" + pendingApt.getId() + "/reject", rc2Token, rejectBody)
        ));

        long okCount = outcomes.stream().filter(o -> o.status() == 200).count();
        long conflictCount = outcomes.stream().filter(o -> o.status() == 409).count();

        assertThat(okCount).isEqualTo(1L);
        assertThat(conflictCount).isEqualTo(1L);

        Appointment finalApt = appointmentRepository.findById(pendingApt.getId()).orElseThrow();
        TimeSlot finalSlot = timeSlotRepository.findById(slot.getId()).orElseThrow();
        if (finalApt.getStatus() == AppointmentStatus.CONFIRMED) {
            assertThat(finalSlot.getBookedCount()).isEqualTo(1);
            assertThat(finalSlot.getStatus()).isEqualTo(TimeSlotStatus.FULL);
            assertThat(finalApt.getConfirmedAt()).isNotNull();
        } else {
            assertThat(finalApt.getStatus()).isEqualTo(AppointmentStatus.REJECTED);
            assertThat(finalSlot.getBookedCount()).isZero();
            assertThat(finalSlot.getStatus()).isEqualTo(TimeSlotStatus.AVAILABLE);
            assertThat(finalApt.getRejectReason()).isNotBlank();
        }
    }

    @Test
    @DisplayName("T24 [FR-APT-02 đa luồng]: 5 Lễ tân check-in đồng thời 5 bệnh nhân cùng ca khám -> 5/5 200 OK và cấp số thứ tự {1, 2, 3, 4, 5} không trùng")
    void frApt02_fiveConcurrentCheckInsSameDoctorShift_allocatesDistinctSequentialQueueNumbers() throws Exception {
        Doctor doctor = createActiveDoctor("t24-checkin-doc");
        LocalDateTime now = LocalDateTime.now(clinicClock).truncatedTo(ChronoUnit.MINUTES);
        LocalDate today = now.toLocalDate();

        // Chọn 5 khung giờ nằm trọn trong cửa sổ check-in hợp lệ [now - 15p, now + 60p] an toàn cả gần nửa đêm
        LocalTime baseStart = now.getHour() < 23
                ? now.toLocalTime().plusMinutes(5)
                : now.toLocalTime().minusMinutes(10);
        int slotDuration = now.getHour() < 23 ? 5 : 2;

        DoctorSchedule schedule = doctorScheduleRepository.saveAndFlush(DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(today)
                .startTime(LocalTime.of(0, 0))
                .endTime(LocalTime.of(23, 59))
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(1)
                .build());
        createdScheduleIds.add(schedule.getId());

        List<Callable<HttpOutcome>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            User rc = createUser("t24-ci-rc" + i, Role.RECEPTIONIST);
            Patient patient = createPatientWithUser("t24-ci-p" + i);
            LocalTime start = baseStart.plusMinutes((long) i * slotDuration);
            LocalTime end = start.plusMinutes(slotDuration);

            TimeSlot slot = timeSlotRepository.saveAndFlush(TimeSlot.builder()
                    .schedule(schedule)
                    .doctor(doctor)
                    .slotDate(today)
                    .startTime(start)
                    .endTime(end)
                    .maxPatients(1)
                    .bookedCount(1)
                    .status(TimeSlotStatus.FULL)
                    .version(0L)
                    .build());
            createdSlotIds.add(slot.getId());

            Appointment apt = createAppointment(patient, doctor, slot, AppointmentStatus.CONFIRMED);
            String rcToken = jwtService.generateAccessToken(rc);
            Long aptId = apt.getId();
            tasks.add(() -> performPatch("/api/v1/appointments/" + aptId + "/check-in", rcToken, null));
        }

        List<HttpOutcome> outcomes = runConcurrently(tasks);
        assertThat(outcomes).allMatch(o -> o.status() == 200);

        Set<Integer> assignedQueues = new HashSet<>();
        for (HttpOutcome outcome : outcomes) {
            JsonNode json = objectMapper.readTree(outcome.body());
            assertThat(json.get("status").asText()).isEqualTo("CHECKED_IN");
            assignedQueues.add(json.get("queueNumber").asInt());
        }
        assertThat(assignedQueues).containsExactlyInAnyOrder(1, 2, 3, 4, 5);
    }

    @Test
    @DisplayName("T24 [FR-EMR-01 đa luồng]: 2 request POST tạo EMR đồng thời cho cùng 1 lịch CHECKED_IN -> đúng 1 201 Created, 1 409 Conflict và chỉ 1 bản ghi DB")
    void frEmr01_twoConcurrentMedicalRecordCreatesForSameAppointment_onlyOneSucceeds() throws Exception {
        Doctor doctor = createActiveDoctor("t24-emr-doc");
        Patient patient = createPatientWithUser("t24-emr-pat");
        LocalDate today = LocalDate.now(clinicClock);

        TimeSlot slot = createBookedSlot(doctor, today, LocalTime.of(9, 0), LocalTime.of(9, 30), 1, 1, TimeSlotStatus.FULL);
        Appointment checkedInApt = createAppointment(patient, doctor, slot, AppointmentStatus.CHECKED_IN);
        String doctorToken = jwtService.generateAccessToken(doctor.getUser());

        String payload = objectMapper.writeValueAsString(Map.of(
                "chiefComplaint", "Đau họng và ho khan 3 ngày liên tiếp",
                "diagnosis", "Viêm họng cấp tính",
                "prescriptions", List.of(Map.of(
                        "medicineName", "Paracetamol 500mg",
                        "dosage", "1 viên",
                        "frequency", "2 lần/ngày",
                        "durationDays", 5,
                        "instructions", "Uống sau ăn"
                ))
        ));

        String url = "/api/v1/appointments/" + checkedInApt.getId() + "/medical-record";
        List<HttpOutcome> outcomes = runConcurrently(List.of(
                () -> performPost(url, doctorToken, payload),
                () -> performPost(url, doctorToken, payload)
        ));

        long createdCount = outcomes.stream().filter(o -> o.status() == 201).count();
        long conflictCount = outcomes.stream().filter(o -> o.status() == 409).count();

        assertThat(createdCount).isEqualTo(1L);
        assertThat(conflictCount).isEqualTo(1L);
        assertThat(medicalRecordRepository.existsByAppointmentId(checkedInApt.getId())).isTrue();

        Integer dbCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM medical_records WHERE appointment_id = ?",
                Integer.class,
                checkedInApt.getId()
        );
        assertThat(dbCount).isEqualTo(1);
    }

    // ==================== HELPERS ====================

    private List<HttpOutcome> runConcurrently(List<Callable<HttpOutcome>> tasks) throws Exception {
        int n = tasks.size();
        ExecutorService executor = Executors.newFixedThreadPool(n);
        CountDownLatch ready = new CountDownLatch(n);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<HttpOutcome>> futures = new ArrayList<>();
        try {
            for (Callable<HttpOutcome> task : tasks) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<HttpOutcome> results = new ArrayList<>();
            for (Future<HttpOutcome> f : futures) {
                results.add(f.get(20, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }

    private HttpOutcome performPost(String url, String token, String jsonBody) throws Exception {
        MvcResult res = mockMvc.perform(post(url)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonBody))
                .andReturn();
        return new HttpOutcome(res.getResponse().getStatus(), res.getResponse().getContentAsString());
    }

    private HttpOutcome performPatch(String url, String token, String jsonBody) throws Exception {
        var req = patch(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (jsonBody != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(jsonBody);
        }
        MvcResult res = mockMvc.perform(req).andReturn();
        return new HttpOutcome(res.getResponse().getStatus(), res.getResponse().getContentAsString());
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
                .patientCode("PAT-T24-" + suffix)
                .fullName("Bệnh nhân " + prefix)
                .phone(user.getPhone())
                .dateOfBirth(LocalDate.of(1993, 6, 15))
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Doctor createActiveDoctor(String prefix) {
        User user = createUser(prefix, Role.DOCTOR);
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .findFirst()
                .orElseThrow();
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Doctor doctor = doctorRepository.saveAndFlush(Doctor.builder()
                .user(user)
                .specialty(specialty)
                .title("ThS.BS")
                .licenseNumber("LIC-T24-" + suffix)
                .yearsOfExperience(10)
                .consultationFee(new BigDecimal("250000"))
                .roomNumber("P.401")
                .status(DoctorStatus.ACTIVE)
                .build());
        createdDoctorIds.add(doctor.getId());
        return doctor;
    }

    private TimeSlot createSingleSlot(Doctor doctor, LocalDate date, LocalTime start, LocalTime end, int maxPatients) {
        return createBookedSlot(doctor, date, start, end, maxPatients, 0, TimeSlotStatus.AVAILABLE);
    }

    private TimeSlot createBookedSlot(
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

    private Appointment createAppointment(Patient patient, Doctor doctor, TimeSlot slot, AppointmentStatus status) {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Appointment apt = appointmentRepository.saveAndFlush(Appointment.builder()
                .appointmentCode("APT-T24-" + suffix)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Triệu chứng kiểm thử đồng thời T24")
                .rescheduleCount(0)
                .requiresReschedule(Boolean.FALSE)
                .build());
        createdAppointmentIds.add(apt.getId());
        return apt;
    }
}
