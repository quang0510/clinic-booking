package com.clinic.booking.controller;

import com.clinic.booking.dto.doctor.SaveDoctorProfileRequest;
import com.clinic.booking.dto.doctor.UpdateDoctorStatusRequest;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.DoctorRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AdminDoctorControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private SpecialtyRepository specialtyRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdDoctorIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdSpecialtyIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        jdbcTemplate.update(
                "DELETE FROM system_audit_logs WHERE action IN ('CREATE_DOCTOR_PROFILE', 'UPDATE_DOCTOR_PROFILE', 'UPDATE_DOCTOR_STATUS')"
        );
        for (Long doctorId : createdDoctorIds) {
            doctorRepository.findById(doctorId).ifPresent(doctorRepository::delete);
        }
        createdDoctorIds.clear();

        for (Long userId : createdUserIds) {
            userRepository.findById(userId).ifPresent(userRepository::delete);
        }
        createdUserIds.clear();

        for (Long specialtyId : createdSpecialtyIds) {
            specialtyRepository.findById(specialtyId).ifPresent(specialtyRepository::delete);
        }
        createdSpecialtyIds.clear();
    }

    @Test
    void adminCreateUpdateAndToggleDoctorProfile_ShouldSucceed() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");
        User newDoctorUser = createDoctorUser("bs.t11.new@clinic.local", "Đỗ Minh Tuấn");
        Specialty pediatrics = specialtyRepository.findByCode("PEDIATRICS").orElseThrow();
        Specialty ent = specialtyRepository.findByCode("ENT").orElseThrow();

        // 1. Tạo hồ sơ bác sĩ mới (FR-DOC-02 AC-1)
        SaveDoctorProfileRequest createReq = new SaveDoctorProfileRequest(
                newDoctorUser.getId(),
                pediatrics.getId(),
                "ThS.BS",
                "CCHN-T11-12345",
                11,
                new BigDecimal("250000.00"),
                "P.305",
                "Chuyên khoa Nhi tổng quát và dinh dưỡng trẻ em.",
                null,
                null
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(newDoctorUser.getId()))
                .andExpect(jsonPath("$.fullName").value("Đỗ Minh Tuấn"))
                .andExpect(jsonPath("$.specialtyCode").value("PEDIATRICS"))
                .andExpect(jsonPath("$.licenseNumber").value("CCHN-T11-12345"))
                .andExpect(jsonPath("$.consultationFee").value(250000.0))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        Long doctorId = created.get("id").asLong();
        createdDoctorIds.add(doctorId);

        // 2. Tra cứu danh sách bác sĩ theo từ khóa
        mockMvc.perform(get("/api/v1/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .param("keyword", "CCHN-T11-12345"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(doctorId));

        // 3. Cập nhật thông tin hồ sơ bác sĩ (FR-DOC-02 A1)
        SaveDoctorProfileRequest updateReq = new SaveDoctorProfileRequest(
                newDoctorUser.getId(),
                ent.getId(),
                "TS.BS",
                "CCHN-T11-12345",
                13,
                new BigDecimal("320000.00"),
                "P.306",
                "Cập nhật tiểu sử chuyên môn Tai Mũi Họng.",
                null,
                DoctorStatus.ACTIVE
        );
        mockMvc.perform(put("/api/v1/admin/doctors/{id}", doctorId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("TS.BS"))
                .andExpect(jsonPath("$.specialtyCode").value("ENT"))
                .andExpect(jsonPath("$.consultationFee").value(320000.0));

        // 4. Chuyển trạng thái sang INACTIVE (FR-DOC-02 A1)
        mockMvc.perform(patch("/api/v1/admin/doctors/{id}/status", doctorId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateDoctorStatusRequest(DoctorStatus.INACTIVE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
    }

    @Test
    void createDoctor_ShouldReturn409_WhenDuplicateLicenseNumber_AC2() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");
        User newDoctorUser = createDoctorUser("bs.t11.dup@clinic.local", "Lê Văn Trùng");
        Specialty cardiology = specialtyRepository.findByCode("CARDIOLOGY").orElseThrow();

        // Trùng số chứng chỉ CCHN-HN-00101 đã seed ở V4
        SaveDoctorProfileRequest duplicateReq = new SaveDoctorProfileRequest(
                newDoctorUser.getId(),
                cardiology.getId(),
                "BS.CKI",
                "CCHN-HN-00101",
                6,
                new BigDecimal("280000"),
                "P.209",
                "Kiểm thử trùng chứng chỉ hành nghề.",
                null,
                null
        );

        mockMvc.perform(post("/api/v1/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("LICENSE_NUMBER_EXISTS"));
    }

    @Test
    void createDoctor_ShouldReturn400_WhenSpecialtyInactive_BR06() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");
        User newDoctorUser = createDoctorUser("bs.t11.inactspec@clinic.local", "Vũ Hải Nam");

        Specialty inactiveSpecialty = specialtyRepository.save(Specialty.builder()
                .code("INACTIVE_SPEC_T11")
                .name("Chuyên khoa tạm ngừng T11")
                .description("Chuyên khoa dùng để kiểm thử BR-06 không cho gán bác sĩ.")
                .isActive(false)
                .build());
        createdSpecialtyIds.add(inactiveSpecialty.getId());

        SaveDoctorProfileRequest req = new SaveDoctorProfileRequest(
                newDoctorUser.getId(),
                inactiveSpecialty.getId(),
                "BS.CKI",
                "CCHN-T11-INACT",
                4,
                new BigDecimal("200000"),
                "P.401",
                null,
                null,
                null
        );

        mockMvc.perform(post("/api/v1/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SPECIALTY_INACTIVE"));
    }

    @Test
    void createDoctor_ShouldReturn400_WhenUserNotDoctorOrNegativeFee() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");
        User patientUser = userRepository.findByEmailIgnoreCase("patient1@clinic.local").orElseThrow();
        Specialty cardiology = specialtyRepository.findByCode("CARDIOLOGY").orElseThrow();

        // User có vai trò PATIENT -> 400 USER_NOT_DOCTOR
        SaveDoctorProfileRequest wrongRoleReq = new SaveDoctorProfileRequest(
                patientUser.getId(),
                cardiology.getId(),
                "BS.CKI",
                "CCHN-T11-WRONGROLE",
                5,
                new BigDecimal("200000"),
                null,
                null,
                null,
                null
        );
        mockMvc.perform(post("/api/v1/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongRoleReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("USER_NOT_DOCTOR"));

        // Phí khám âm -> 400 VALIDATION_ERROR (FR-DOC-02 E2)
        SaveDoctorProfileRequest negativeFeeReq = new SaveDoctorProfileRequest(
                patientUser.getId(),
                cardiology.getId(),
                "BS.CKI",
                "CCHN-T11-NEGFEE",
                5,
                new BigDecimal("-50000"),
                null,
                null,
                null,
                null
        );
        mockMvc.perform(post("/api/v1/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(negativeFeeReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
    }

    @Test
    void adminDoctorEndpoints_ShouldEnforceAdminOnlyRbac() throws Exception {
        String adminToken = bearerTokenFor("admin@clinic.local");
        String patientToken = bearerTokenFor("patient1@clinic.local");
        String doctorToken = bearerTokenFor("bs.nguyenvanan@clinic.local");
        String receptionistToken = bearerTokenFor("reception@clinic.local");

        // Admin truy cập thành công và thấy dữ liệu mẫu V4
        mockMvc.perform(get("/api/v1/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(4)))
                .andExpect(jsonPath("$[*].licenseNumber", hasItem("CCHN-HN-00101")));

        // Chưa đăng nhập -> 401
        mockMvc.perform(get("/api/v1/admin/doctors"))
                .andExpect(status().isUnauthorized());

        // Vai trò không phải ADMIN -> 403
        for (String token : List.of(patientToken, doctorToken, receptionistToken)) {
            mockMvc.perform(get("/api/v1/admin/doctors")
                            .header(HttpHeaders.AUTHORIZATION, token))
                    .andExpect(status().isForbidden());
        }
    }

    private User createDoctorUser(String email, String fullName) {
        User user = userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName(fullName)
                .phone("0908111222")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    private String bearerTokenFor(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return "Bearer " + jwtService.generateAccessToken(user);
    }
}
