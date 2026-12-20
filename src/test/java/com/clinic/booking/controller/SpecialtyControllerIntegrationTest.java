package com.clinic.booking.controller;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.specialty.SaveSpecialtyRequest;
import com.clinic.booking.dto.specialty.UpdateSpecialtyStatusRequest;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.User;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class SpecialtyControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SpecialtyRepository specialtyRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdSpecialtyIds = new ArrayList<>();
    private final List<String> createdAppointmentCodes = new ArrayList<>();
    private final List<Long> createdSlotIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (String code : createdAppointmentCodes) {
            jdbcTemplate.update("DELETE FROM appointments WHERE appointment_code = ?", code);
        }
        createdAppointmentCodes.clear();

        for (Long slotId : createdSlotIds) {
            jdbcTemplate.update("DELETE FROM time_slots WHERE id = ?", slotId);
        }
        createdSlotIds.clear();

        for (Long scheduleId : createdScheduleIds) {
            jdbcTemplate.update("DELETE FROM doctor_schedules WHERE id = ?", scheduleId);
        }
        createdScheduleIds.clear();

        jdbcTemplate.update(
                "DELETE FROM system_audit_logs WHERE action IN ('CREATE_SPECIALTY', 'UPDATE_SPECIALTY', 'UPDATE_SPECIALTY_STATUS')"
        );

        for (Long id : createdSpecialtyIds) {
            specialtyRepository.findById(id).ifPresent(specialtyRepository::delete);
        }
        createdSpecialtyIds.clear();

        // Đảm bảo chuyên khoa mẫu CARDIOLOGY luôn ở trạng thái ACTIVE
        specialtyRepository.findByCode("CARDIOLOGY").ifPresent(s -> {
            if (!Boolean.TRUE.equals(s.getIsActive())) {
                s.setIsActive(true);
                specialtyRepository.save(s);
            }
        });
    }

    @Test
    void publicGetSpecialties_ShouldReturnActiveSpecialtiesWithDoctorCount() throws Exception {
        mockMvc.perform(get("/api/v1/specialties"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(4)))
                .andExpect(jsonPath("$[*].code", hasItem("CARDIOLOGY")))
                .andExpect(jsonPath("$[0].doctorCount").isNumber());
    }

    @Test
    void adminCrudSpecialty_ShouldCreateUpdateDeactivateAndFilter() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");

        SaveSpecialtyRequest createReq = new SaveSpecialtyRequest(
                "OPHTHALMOLOGY_T11",
                "Nhãn khoa T11",
                "Khám và điều trị tật khúc xạ, viêm kết mạc và các bệnh lý về mắt.",
                true
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/specialties")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("OPHTHALMOLOGY_T11"))
                .andExpect(jsonPath("$.name").value("Nhãn khoa T11"))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.doctorCount").value(0))
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        Long specialtyId = created.get("id").asLong();
        createdSpecialtyIds.add(specialtyId);

        // Chuyên khoa mới xuất hiện trong danh sách công khai (FR-DOC-01 AC-1)
        mockMvc.perform(get("/api/v1/specialties"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", hasItem("OPHTHALMOLOGY_T11")));

        // Cập nhật tên & mô tả
        SaveSpecialtyRequest updateReq = new SaveSpecialtyRequest(
                "OPHTHALMOLOGY_T11",
                "Mắt - Nhãn khoa T11",
                "Khám chuyên sâu bệnh lý mắt, đo khúc xạ và theo dõi võng mạc.",
                true
        );
        mockMvc.perform(put("/api/v1/specialties/{id}", specialtyId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mắt - Nhãn khoa T11"));

        // Tắt hoạt động khi không có lịch tương lai -> 200 OK
        mockMvc.perform(patch("/api/v1/specialties/{id}/status", specialtyId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateSpecialtyStatusRequest(false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));

        // Ẩn khỏi danh sách công khai nhưng vẫn tra cứu được ở /api/v1/admin/specialties?isActive=false (FR-DOC-01 A1)
        mockMvc.perform(get("/api/v1/specialties"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", not(hasItem("OPHTHALMOLOGY_T11"))));

        mockMvc.perform(get("/api/v1/admin/specialties")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .param("isActive", "false")
                        .param("keyword", "Nhãn khoa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", hasItem("OPHTHALMOLOGY_T11")));
    }

    @Test
    void createSpecialty_ShouldReturn409_WhenDuplicateCodeOrName() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");

        SaveSpecialtyRequest duplicateCodeReq = new SaveSpecialtyRequest(
                "CARDIOLOGY",
                "Tim mạch khác tên",
                "Mô tả chuyên khoa hợp lệ dài trên 10 ký tự.",
                true
        );
        mockMvc.perform(post("/api/v1/specialties")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateCodeReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SPECIALTY_CODE_EXISTS"));

        SaveSpecialtyRequest duplicateNameReq = new SaveSpecialtyRequest(
                "CARDIOLOGY_DUP_NAME",
                "Nội Tim mạch",
                "Mô tả chuyên khoa hợp lệ dài trên 10 ký tự.",
                true
        );
        mockMvc.perform(post("/api/v1/specialties")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateNameReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SPECIALTY_NAME_EXISTS"));
    }

    @Test
    void deactivateSpecialty_ShouldReturn400_WhenFutureConfirmedAppointmentExists_TC04() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");
        Specialty cardiology = specialtyRepository.findByCode("CARDIOLOGY").orElseThrow();

        Long cardioDoctorId = jdbcTemplate.queryForObject(
                "SELECT id FROM doctors WHERE specialty_id = ? LIMIT 1",
                Long.class,
                cardiology.getId()
        );
        Long patientId = jdbcTemplate.queryForObject(
                "SELECT id FROM patients WHERE patient_code = 'PAT-20261201-0002'",
                Long.class
        );
        Long adminUserId = userRepository.findByEmailIgnoreCase("admin@clinic.local").orElseThrow().getId();

        LocalDate tomorrow = LocalDate.now(TimeConfig.CLINIC_ZONE).plusDays(1);
        jdbcTemplate.update(
                "INSERT INTO doctor_schedules (doctor_id, work_date, start_time, end_time, slot_duration_minutes, max_patients_per_slot, created_by) VALUES (?, ?, TIME '09:00:00', TIME '10:00:00', 30, 1, ?)",
                cardioDoctorId, tomorrow, adminUserId
        );
        Long scheduleId = jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM doctor_schedules WHERE doctor_id = ? AND work_date = ?",
                Long.class,
                cardioDoctorId, tomorrow
        );
        createdScheduleIds.add(scheduleId);

        jdbcTemplate.update(
                "INSERT INTO time_slots (schedule_id, doctor_id, slot_date, start_time, end_time, max_patients, booked_count, status, version) VALUES (?, ?, ?, TIME '09:00:00', TIME '09:30:00', 1, 1, 'FULL', 1)",
                scheduleId, cardioDoctorId, tomorrow
        );
        Long slotId = jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM time_slots WHERE schedule_id = ?",
                Long.class,
                scheduleId
        );
        createdSlotIds.add(slotId);

        String appointmentCode = "APT-T11-TC04-0001";
        jdbcTemplate.update(
                "INSERT INTO appointments (appointment_code, patient_id, doctor_id, time_slot_id, status, symptoms) VALUES (?, ?, ?, ?, 'CONFIRMED', 'Kiểm tra TC-04 BR-06')",
                appointmentCode, patientId, cardioDoctorId, slotId
        );
        createdAppointmentCodes.add(appointmentCode);

        mockMvc.perform(patch("/api/v1/specialties/{id}/status", cardiology.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateSpecialtyStatusRequest(false))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SPECIALTY_HAS_UPCOMING_APPOINTMENTS"))
                .andExpect(jsonPath("$.message", containsString("BR-06")));

        // Chuyên khoa vẫn giữ isActive = true (TC-04)
        Specialty reloaded = specialtyRepository.findById(cardiology.getId()).orElseThrow();
        assertThat(reloaded.getIsActive()).isTrue();
    }

    @Test
    void specialtyMutationsAndAdminEndpoints_ShouldValidatePayloadAndEnforceAdminRbac() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");
        String patientToken = bearerTokenFor("patient1@clinic.local");
        String doctorToken = bearerTokenFor("bs.nguyenvanan@clinic.local");
        String receptionistToken = bearerTokenFor("reception@clinic.local");

        // Sai định dạng code (chữ thường) & mô tả quá ngắn -> 400 VALIDATION_ERROR
        SaveSpecialtyRequest invalidReq = new SaveSpecialtyRequest("bad-code", "A", "ngắn", true);
        mockMvc.perform(post("/api/v1/specialties")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        // Chưa đăng nhập -> 401
        mockMvc.perform(get("/api/v1/admin/specialties"))
                .andExpect(status().isUnauthorized());

        // Vai trò không phải ADMIN -> 403
        SaveSpecialtyRequest validReq = new SaveSpecialtyRequest(
                "ORTHOPEDICS_T11",
                "Cơ Xương Khớp T11",
                "Khám và điều trị các bệnh lý cơ xương khớp, thoái hóa khớp.",
                true
        );
        for (String token : List.of(patientToken, doctorToken, receptionistToken)) {
            mockMvc.perform(post("/api/v1/specialties")
                            .header(HttpHeaders.AUTHORIZATION, token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(validReq)))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/v1/admin/specialties")
                            .header(HttpHeaders.AUTHORIZATION, token))
                    .andExpect(status().isForbidden());
        }
    }

    private String bearerTokenFor(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return "Bearer " + jwtService.generateAccessToken(user);
    }
}
