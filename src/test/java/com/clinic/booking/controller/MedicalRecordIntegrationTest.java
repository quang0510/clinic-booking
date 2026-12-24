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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task T22 (F09): Integration Tests cho POST/PUT /api/v1/appointments/{id}/medical-record
 * và PATCH /api/v1/appointments/{id}/medical-record/addendum (FR-EMR-01, BR-17, TC-13, TC-14).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class MedicalRecordIntegrationTest {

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
    @DisplayName("TC-13 / FR-EMR-01: Bác sĩ tạo bệnh án + 2 đơn thuốc, sau đó cập nhật thay thế danh sách thuốc")
    void createAndUpdateMedicalRecord_withPrescriptions_persistsCorrectly() throws Exception {
        Doctor assignedDoctor = createDoctor("BS. Phụ Trách EMR");
        Patient patient = createPatient("Bệnh Nhân EMR 1");
        Appointment appointment = createAppointment(assignedDoctor, patient, AppointmentStatus.CHECKED_IN, null);
        String doctorToken = jwtService.generateAccessToken(assignedDoctor.getUser());

        LocalDate followUp = appointment.getTimeSlot().getSlotDate().plusDays(7);
        Map<String, Object> createPayload = Map.of(
                "chiefComplaint", "Đau rát họng, ho khan và sốt nhẹ 2 ngày",
                "vitalSigns", "HA 120/80, Nhiệt độ 37.8C",
                "diagnosis", "Viêm họng cấp",
                "icd10Code", "J02.9",
                "labResults", "Test nhanh cúm âm tính",
                "doctorNotes", "Uống nhiều nước ấm",
                "followUpDate", followUp.toString(),
                "prescriptions", List.of(
                        Map.of(
                                "medicineName", "Paracetamol 500mg",
                                "dosage", "1 viên",
                                "frequency", "2 lần/ngày",
                                "durationDays", 5,
                                "instructions", "Uống sau ăn"
                        ),
                        Map.of(
                                "medicineName", "Amoxicillin 500mg",
                                "dosage", "1 viên",
                                "frequency", "3 lần/ngày",
                                "durationDays", 7,
                                "instructions", "Uống đủ liều"
                        )
                )
        );

        mockMvc.perform(post("/api/v1/appointments/{id}/medical-record", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointmentId").value(appointment.getId()))
                .andExpect(jsonPath("$.diagnosis").value("Viêm họng cấp"))
                .andExpect(jsonPath("$.isLockedAfter24h").value(false))
                .andExpect(jsonPath("$.prescriptions.length()").value(2));

        MedicalRecord savedRecord = medicalRecordRepository.findByAppointmentId(appointment.getId()).orElseThrow();
        List<Prescription> savedPrescriptions = prescriptionRepository.findByMedicalRecordIdOrderByIdAsc(savedRecord.getId());
        assertThat(savedPrescriptions).hasSize(2);

        // PUT cập nhật chẩn đoán và thay 2 thuốc thành 1 thuốc
        Map<String, Object> updatePayload = Map.of(
                "chiefComplaint", "Đau rát họng và ho có đờm nhẹ",
                "diagnosis", "Viêm họng cấp có đờm",
                "icd10Code", "J02.9",
                "followUpDate", followUp.plusDays(3).toString(),
                "prescriptions", List.of(
                        Map.of(
                                "medicineName", "Acetylcysteine 200mg",
                                "dosage", "1 gói",
                                "frequency", "2 lần/ngày",
                                "durationDays", 5,
                                "instructions", "Pha nước ấm uống sau ăn"
                        )
                )
        );

        mockMvc.perform(put("/api/v1/appointments/{id}/medical-record", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updatePayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosis").value("Viêm họng cấp có đờm"))
                .andExpect(jsonPath("$.prescriptions.length()").value(1))
                .andExpect(jsonPath("$.prescriptions[0].medicineName").value("Acetylcysteine 200mg"));

        List<Prescription> updatedPrescriptions = prescriptionRepository.findByMedicalRecordIdOrderByIdAsc(savedRecord.getId());
        assertThat(updatedPrescriptions).hasSize(1);
        assertThat(updatedPrescriptions.get(0).getMedicineName()).isEqualTo("Acetylcysteine 200mg");
    }

    @Test
    @DisplayName("TC-14 / BR-17: Khóa PUT chỉnh sửa sau 24 giờ COMPLETED (403) và cho phép PATCH addendum kèm timestamp")
    void lockAfter24Hours_blocksPutAndAllowsAddendum() throws Exception {
        Doctor assignedDoctor = createDoctor("BS. Test Khóa 24h");
        Patient patient = createPatient("Bệnh Nhân Khóa 24h");
        LocalDateTime completed26HoursAgo = LocalDateTime.now(clinicClock).minusHours(26);
        Appointment appointment = createAppointment(assignedDoctor, patient, AppointmentStatus.COMPLETED, completed26HoursAgo);

        MedicalRecord record = medicalRecordRepository.save(MedicalRecord.builder()
                .appointment(appointment)
                .patient(patient)
                .doctor(assignedDoctor)
                .visitDate(appointment.getTimeSlot().getSlotDate())
                .chiefComplaint("Đau thượng vị và ợ chua 3 ngày")
                .diagnosis("Viêm dạ dày cấp")
                .createdAt(completed26HoursAgo)
                .updatedAt(completed26HoursAgo)
                .build());

        String doctorToken = jwtService.generateAccessToken(assignedDoctor.getUser());

        // PUT sửa diagnosis sau 26h -> 403 Forbidden
        Map<String, Object> putPayload = Map.of(
                "chiefComplaint", "Đau thượng vị và ợ chua 3 ngày",
                "diagnosis", "Loét dạ dày tá tràng",
                "prescriptions", List.of()
        );

        mockMvc.perform(put("/api/v1/appointments/{id}/medical-record", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(putPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("MEDICAL_RECORD_LOCKED_AFTER_24H"));

        // Kiểm tra diagnosis gốc không bị thay đổi
        MedicalRecord unchanged = medicalRecordRepository.findById(record.getId()).orElseThrow();
        assertThat(unchanged.getDiagnosis()).isEqualTo("Viêm dạ dày cấp");

        // PATCH addendum sau 26h -> 200 OK
        Map<String, Object> addendumPayload = Map.of(
                "addendumNotes", "Bổ sung kết quả nội soi HP dương tính, hẹn tái khám."
        );

        mockMvc.perform(patch("/api/v1/appointments/{id}/medical-record/addendum", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(addendumPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosis").value("Viêm dạ dày cấp"))
                .andExpect(jsonPath("$.isLockedAfter24h").value(true))
                .andExpect(jsonPath("$.addendumNotes").value(org.hamcrest.Matchers.containsString(
                        "Bổ sung kết quả nội soi HP dương tính, hẹn tái khám."
                )));
    }

    @Test
    @DisplayName("FR-EMR-01 E1 & E2: Chặn bác sĩ khác, Lễ tân, Bệnh nhân (403) và validate thiếu diagnosis/đơn thuốc sai (400)")
    void rbacOwnershipAndValidation_enforcedProperly() throws Exception {
        Doctor assignedDoctor = createDoctor("BS. Chính");
        Doctor otherDoctor = createDoctor("BS. Khác");
        User receptionist = createUser(Role.RECEPTIONIST, "Lễ Tân EMR");
        Patient patient = createPatient("Bệnh Nhân RBAC EMR");
        Appointment appointment = createAppointment(assignedDoctor, patient, AppointmentStatus.CHECKED_IN, null);

        Map<String, Object> validPayload = Map.of(
                "chiefComplaint", "Ho kéo dài hơn 1 tuần",
                "diagnosis", "Viêm phế quản cấp",
                "prescriptions", List.of()
        );

        // Bác sĩ khác -> 403 FORBIDDEN_APPOINTMENT_ACCESS
        mockMvc.perform(post("/api/v1/appointments/{id}/medical-record", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateAccessToken(otherDoctor.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_APPOINTMENT_ACCESS"));

        // Lễ tân -> 403 ACCESS_DENIED
        mockMvc.perform(post("/api/v1/appointments/{id}/medical-record", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateAccessToken(receptionist))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // Bệnh nhân -> 403 ACCESS_DENIED
        mockMvc.perform(post("/api/v1/appointments/{id}/medical-record", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateAccessToken(patient.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // Thiếu diagnosis & durationDays = 0 -> 400 VALIDATION_ERROR
        Map<String, Object> invalidPayload = Map.of(
                "chiefComplaint", "Ho kéo dài hơn 1 tuần",
                "diagnosis", "",
                "prescriptions", List.of(
                        Map.of(
                                "medicineName", "A",
                                "dosage", "",
                                "frequency", "2 lần/ngày",
                                "durationDays", 0
                        )
                )
        );

        mockMvc.perform(post("/api/v1/appointments/{id}/medical-record", appointment.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateAccessToken(assignedDoctor.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidPayload)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
    }

    private User createUser(Role role, String fullName) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .email(role.name().toLowerCase() + ".emr." + suffix + "@clinic.vn")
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
                .licenseNumber("EMR-" + suffix.toUpperCase())
                .title("Bác sĩ CKI")
                .consultationFee(BigDecimal.valueOf(250_000))
                .roomNumber("P201")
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
                .patientCode("PT-EMR-" + suffix.toUpperCase())
                .fullName(fullName)
                .phone(user.getPhone())
                .build());
        createdPatientIds.add(patient.getId());
        return patient;
    }

    private Appointment createAppointment(
            Doctor doctor,
            Patient patient,
            AppointmentStatus status,
            LocalDateTime completedAt
    ) {
        LocalDate slotDate = LocalDate.now(clinicClock);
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
        Appointment appointment = appointmentRepository.saveAndFlush(Appointment.builder()
                .appointmentCode("APT-EMR-" + suffix)
                .patient(patient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .symptoms("Triệu chứng thử nghiệm EMR")
                .rescheduleCount(0)
                .requiresReschedule(false)
                .checkedInAt(LocalDateTime.now(clinicClock).minusHours(27))
                .completedAt(completedAt)
                .build());
        createdAppointmentIds.add(appointment.getId());
        return appointment;
    }
}
