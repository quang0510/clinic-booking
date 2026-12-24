package com.clinic.booking.controller;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.MedicalRecord;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Prescription;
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
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.PrescriptionRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T23 (F09): Integration Tests cho API Xem lịch sử & chi tiết hồ sơ bệnh án
 * (FR-EMR-02, BR-18, TC-13).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class MedicalRecordHistoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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
    private PrescriptionRepository prescriptionRepository;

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
    void tearDown() {
        for (Long appointmentId : createdAppointmentIds) {
            medicalRecordRepository.findByAppointmentId(appointmentId).ifPresent(record -> {
                jdbcTemplate.update("DELETE FROM prescriptions WHERE medical_record_id = ?", record.getId());
                jdbcTemplate.update("DELETE FROM system_audit_logs WHERE target_entity = 'MEDICAL_RECORD' AND target_id = ?",
                        String.valueOf(record.getId()));
                medicalRecordRepository.deleteById(record.getId());
            });
            jdbcTemplate.update("DELETE FROM notifications WHERE appointment_id = ?", appointmentId);
            appointmentRepository.deleteById(appointmentId);
        }
        createdAppointmentIds.clear();

        for (Long slotId : createdSlotIds) {
            timeSlotRepository.deleteById(slotId);
        }
        createdSlotIds.clear();

        for (Long scheduleId : createdScheduleIds) {
            doctorScheduleRepository.deleteById(scheduleId);
        }
        createdScheduleIds.clear();

        for (Long doctorId : createdDoctorIds) {
            doctorRepository.deleteById(doctorId);
        }
        createdDoctorIds.clear();

        for (Long patientId : createdPatientIds) {
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE target_entity = 'PATIENT' AND target_id = ?",
                    String.valueOf(patientId));
            patientRepository.deleteById(patientId);
        }
        createdPatientIds.clear();

        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", userId);
            userRepository.deleteById(userId);
        }
        createdUserIds.clear();
    }

    @Test
    @DisplayName("FR-EMR-02 AC-1: Bác sĩ có lịch khám xem đủ 3 hồ sơ theo visitDate DESC, kèm đơn thuốc & ghi system_audit_logs")
    void doctorViewsPatientMedicalHistory_sortedNewestFirstAndAudited() throws Exception {
        Doctor assignedDoctor = createDoctor("BS. Xem Lịch Sử");
        Patient patientX = createPatient("Bệnh Nhân X 3 Lần Khám");

        LocalDate today = LocalDate.now(clinicClock);
        LocalDate date1 = today.minusDays(30);
        LocalDate date2 = today.minusDays(15);
        LocalDate date3 = today.minusDays(2);

        Appointment apt1 = createAppointment(assignedDoctor, patientX, date1, AppointmentStatus.COMPLETED);
        Appointment apt2 = createAppointment(assignedDoctor, patientX, date2, AppointmentStatus.COMPLETED);
        Appointment apt3 = createAppointment(assignedDoctor, patientX, date3, AppointmentStatus.COMPLETED);

        createMedicalRecordWithPrescription(apt1, date1, "Cảm cúm thông thường", "Vitamin C 500mg");
        createMedicalRecordWithPrescription(apt2, date2, "Viêm dạ dày nhẹ", "Omeprazole 20mg");
        createMedicalRecordWithPrescription(apt3, date3, "Viêm họng cấp", "Paracetamol 500mg");

        String doctorToken = jwtService.generateAccessToken(assignedDoctor.getUser());

        // 1. Xem toàn bộ 3 hồ sơ -> mới nhất trước (date3 -> date2 -> date1)
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[0].visitDate").value(date3.toString()))
                .andExpect(jsonPath("$.content[0].diagnosis").value("Viêm họng cấp"))
                .andExpect(jsonPath("$.content[0].prescriptions[0].medicineName").value("Paracetamol 500mg"))
                .andExpect(jsonPath("$.content[1].visitDate").value(date2.toString()))
                .andExpect(jsonPath("$.content[1].diagnosis").value("Viêm dạ dày nhẹ"))
                .andExpect(jsonPath("$.content[2].visitDate").value(date1.toString()))
                .andExpect(jsonPath("$.content[2].diagnosis").value("Cảm cúm thông thường"));

        // Kiểm tra đã ghi 1 bản ghi truy cập vào system_audit_logs
        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM system_audit_logs WHERE actor_user_id = ? AND action = 'VIEW_PATIENT_MEDICAL_RECORDS' AND target_entity = 'PATIENT' AND target_id = ?",
                Integer.class,
                assignedDoctor.getUser().getId(),
                String.valueOf(patientX.getId())
        );
        assertThat(auditCount).isEqualTo(1);

        // 2. Lọc theo fromDate & toDate -> chỉ trả về lần khám giữa (date2)
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .param("fromDate", date2.minusDays(1).toString())
                        .param("toDate", date2.plusDays(1).toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].diagnosis").value("Viêm dạ dày nhẹ"));

        // 3. Phân trang page=0, size=2
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .param("page", "0")
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    @DisplayName("TC-13 / FR-EMR-02 AC-2 & E1 / BR-18: Chính bệnh nhân xem được; chặn Lễ tân, Admin, bệnh nhân khác và bác sĩ khác (403)")
    void rbacAndAntiIdor_enforcedForAllMedicalRecordReadEndpoints() throws Exception {
        Doctor assignedDoctor = createDoctor("BS. Phụ Trách X");
        Doctor unrelatedDoctor = createDoctor("BS. Không Liên Quan");
        Patient patientX = createPatient("Bệnh Nhân X");
        Patient patientY = createPatient("Bệnh Nhân Y");
        User receptionist = createUser(Role.RECEPTIONIST, "Lễ Tân Chặn EMR");
        User admin = createUser(Role.ADMIN, "Admin Chặn EMR");

        LocalDate visitDate = LocalDate.now(clinicClock).minusDays(1);
        Appointment aptX = createAppointment(assignedDoctor, patientX, visitDate, AppointmentStatus.COMPLETED);
        createMedicalRecordWithPrescription(aptX, visitDate, "Tăng huyết áp độ 1", "Amlodipine 5mg");

        String patientXToken = jwtService.generateAccessToken(patientX.getUser());
        String patientYToken = jwtService.generateAccessToken(patientY.getUser());
        String receptionistToken = jwtService.generateAccessToken(receptionist);
        String adminToken = jwtService.generateAccessToken(admin);
        String unrelatedDoctorToken = jwtService.generateAccessToken(unrelatedDoctor.getUser());

        // Bệnh nhân X tự xem qua /patients/me/medical-records -> 200 OK
        mockMvc.perform(get("/api/v1/patients/me/medical-records")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientXToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].diagnosis").value("Tăng huyết áp độ 1"));

        // Bệnh nhân X tự xem qua /patients/{id}/medical-records -> 200 OK
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientXToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // Bệnh nhân X tự xem chi tiết theo appointmentId -> 200 OK
        mockMvc.perform(get("/api/v1/appointments/{appointmentId}/medical-record", aptX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientXToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosis").value("Tăng huyết áp độ 1"))
                .andExpect(jsonPath("$.prescriptions[0].medicineName").value("Amlodipine 5mg"));

        // Bệnh nhân Y gọi xem lịch sử bệnh án của X -> 403 FORBIDDEN_EMR_ACCESS
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientYToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_EMR_ACCESS"));

        // Bệnh nhân Y gọi xem chi tiết bệnh án của X -> 403 FORBIDDEN_EMR_ACCESS
        mockMvc.perform(get("/api/v1/appointments/{appointmentId}/medical-record", aptX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientYToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_EMR_ACCESS"));

        // Lễ tân gọi xem lịch sử & chi tiết EMR -> 403 ACCESS_DENIED (BR-18, AC-2)
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/appointments/{appointmentId}/medical-record", aptX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // Admin gọi xem lịch sử EMR -> 403 ACCESS_DENIED
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // Bác sĩ khác không có lịch khám với X -> 403 FORBIDDEN_EMR_ACCESS (BR-18)
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patientX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + unrelatedDoctorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_EMR_ACCESS"));

        mockMvc.perform(get("/api/v1/appointments/{appointmentId}/medical-record", aptX.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + unrelatedDoctorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_EMR_ACCESS"));
    }

    @Test
    @DisplayName("FR-EMR-02 E2 & Biên: Bệnh nhân chưa có hồ sơ trả danh sách rỗng, fromDate > toDate trả 400, patientId không tồn tại trả 404")
    void emptyHistoryAndValidationEdgeCases() throws Exception {
        Doctor doctor = createDoctor("BS. Test Biên EMR");
        Patient newPatient = createPatient("Bệnh Nhân Mới Chưa Khám");

        String patientToken = jwtService.generateAccessToken(newPatient.getUser());
        String doctorToken = jwtService.generateAccessToken(doctor.getUser());

        // Bệnh nhân chưa có lịch sử bệnh án -> 200 OK, content rỗng
        mockMvc.perform(get("/api/v1/patients/me/medical-records")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0));

        // fromDate > toDate -> 400 INVALID_DATE_RANGE
        mockMvc.perform(get("/api/v1/patients/me/medical-records")
                        .param("fromDate", "2026-12-25")
                        .param("toDate", "2026-12-20")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_DATE_RANGE"));

        // Bác sĩ tra cứu patientId không tồn tại -> 404 NOT_FOUND
        mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", 999_999L)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isNotFound());
    }

    private User createUser(Role role, String fullName) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .email(role.name().toLowerCase() + ".emrh." + suffix + "@clinic.vn")
                .passwordHash(passwordEncoder.encode("Password@123"))
                .fullName(fullName)
                .phone("09" + String.format("%08d", Math.abs(suffix.hashCode()) % 100_000_000))
                .role(role)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    private Doctor createDoctor(String fullName) {
        User user = createUser(Role.DOCTOR, fullName);
        Specialty specialty = specialtyRepository.findAll().stream().findFirst().orElseThrow();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Doctor doctor = doctorRepository.saveAndFlush(Doctor.builder()
                .user(user)
                .specialty(specialty)
                .licenseNumber("EMRH-" + suffix.toUpperCase())
                .title("Bác sĩ CKI")
                .consultationFee(BigDecimal.valueOf(250_000))
                .roomNumber("P202")
                .status(DoctorStatus.ACTIVE)
                .build());
        createdDoctorIds.add(doctor.getId());
        return doctor;
    }

    private Patient createPatient(String fullName) {
        User user = createUser(Role.PATIENT, fullName);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Patient patient = patientRepository.saveAndFlush(Patient.builder()
                .user(user)
                .patientCode("PT-EMRH-" + suffix.toUpperCase())
                .fullName(fullName)
                .phone(user.getPhone())
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Appointment createAppointment(
            Doctor doctor,
            Patient patient,
            LocalDate slotDate,
            AppointmentStatus status
    ) {
        DoctorSchedule schedule = doctorScheduleRepository.saveAndFlush(DoctorSchedule.builder()
                .doctor(doctor)
                .workDate(slotDate)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(12, 0))
                .slotDurationMinutes(30)
                .maxPatientsPerSlot(1)
                .build());
        createdScheduleIds.add(schedule.getId());

        TimeSlot slot = timeSlotRepository.saveAndFlush(TimeSlot.builder()
                .doctor(doctor)
                .schedule(schedule)
                .slotDate(slotDate)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .maxPatients(1)
                .bookedCount(1)
                .status(TimeSlotStatus.FULL)
                .build());
        createdSlotIds.add(slot.getId());

        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        LocalDateTime completedAt = status == AppointmentStatus.COMPLETED ? slotDate.atTime(9, 30) : null;
        Appointment appointment = appointmentRepository.saveAndFlush(Appointment.builder()
                .appointmentCode("APT-EMRH-" + suffix)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Triệu chứng thử nghiệm lịch sử EMR")
                .rescheduleCount(0)
                .requiresReschedule(false)
                .checkedInAt(slotDate.atTime(8, 55))
                .completedAt(completedAt)
                .build());
        createdAppointmentIds.add(appointment.getId());
        return appointment;
    }

    private MedicalRecord createMedicalRecordWithPrescription(
            Appointment appointment,
            LocalDate visitDate,
            String diagnosis,
            String medicineName
    ) {
        MedicalRecord record = medicalRecordRepository.saveAndFlush(MedicalRecord.builder()
                .appointment(appointment)
                .patient(appointment.getPatient())
                .doctor(appointment.getDoctor())
                .visitDate(visitDate)
                .chiefComplaint("Triệu chứng lâm sàng ngày " + visitDate)
                .diagnosis(diagnosis)
                .createdAt(visitDate.atTime(9, 20))
                .updatedAt(visitDate.atTime(9, 20))
                .build());

        prescriptionRepository.saveAndFlush(Prescription.builder()
                .medicalRecord(record)
                .medicineName(medicineName)
                .dosage("1 viên")
                .frequency("2 lần/ngày")
                .durationDays(5)
                .instructions("Uống sau ăn")
                .build());

        return record;
    }
}
