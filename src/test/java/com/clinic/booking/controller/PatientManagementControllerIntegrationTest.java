package com.clinic.booking.controller;

import com.clinic.booking.dto.patient.CreateWalkInPatientRequest;
import com.clinic.booking.dto.patient.UpdateAdminPatientRequest;
import com.clinic.booking.entity.Gender;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.PatientRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PatientManagementControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdPatientIds = new ArrayList<>();
    private final List<String> createdUserEmails = new ArrayList<>();

    @AfterEach
    void cleanupTestArtifacts() {
        jdbcTemplate.update(
                "DELETE FROM system_audit_logs WHERE action IN ('CREATE_WALK_IN_PATIENT', 'UPDATE_PATIENT_ADMIN_INFO', 'DEACTIVATE_PATIENT_ACCOUNT', 'DELETE_PATIENT_PROFILE')"
        );
        for (Long patientId : createdPatientIds) {
            patientRepository.findById(patientId).ifPresent(patientRepository::delete);
        }
        createdPatientIds.clear();

        for (String email : createdUserEmails) {
            userRepository.findByEmailIgnoreCase(email).ifPresent(userRepository::delete);
        }
        createdUserEmails.clear();

        // Đảm bảo seed patient2 luôn ở trạng thái ACTIVE & dữ liệu gốc sau test
        userRepository.findByEmailIgnoreCase("patient2@clinic.local").ifPresent(u -> {
            u.setStatus(UserStatus.ACTIVE);
            u.setFullName("Trần Ngọc Linh");
            u.setPhone("0913000002");
            userRepository.save(u);
            patientRepository.findByUserId(u.getId()).ifPresent(p -> {
                p.setFullName("Trần Ngọc Linh");
                p.setPhone("0913000002");
                p.setAddress("45 Cầu Giấy, Cầu Giấy, Hà Nội");
                patientRepository.save(p);
            });
        });
    }

    @Test
    void searchPatients_byPhoneNameCodeEmail_worksForStaffAndExcludesMedicalDiagnosis_AC1_BR18() throws Exception {
        String receptionistToken = accessTokenFor("reception@clinic.local");
        String doctorToken = accessTokenFor("bs.nguyenvanan@clinic.local");
        String adminToken = accessTokenFor("admin@clinic.local");

        // Tìm theo SĐT (FR-PAT-02 AC-1)
        mockMvc.perform(get("/api/v1/patients")
                        .param("keyword", "0913000001")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].patientCode").value("PAT-20261201-0001"))
                .andExpect(jsonPath("$.content[0].fullName").value("Nguyễn Minh Khôi"))
                .andExpect(jsonPath("$.content[0].email").value("patient1@clinic.local"))
                .andExpect(jsonPath("$.content[0].isWalkIn").value(false))
                .andExpect(jsonPath("$.content[0].diagnosis").doesNotExist())
                .andExpect(jsonPath("$.content[0].prescriptions").doesNotExist());

        // Tìm khách walk-in (user_id = NULL) theo tên bởi Bác sĩ
        mockMvc.perform(get("/api/v1/patients")
                        .param("keyword", "Phạm Quốc Bảo")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].patientCode").value("PAT-20261201-0003"))
                .andExpect(jsonPath("$.content[0].isWalkIn").value(true))
                .andExpect(jsonPath("$.content[0].userId").doesNotExist());

        // Tìm theo email bởi Admin
        mockMvc.perform(get("/api/v1/patients")
                        .param("keyword", "patient2@clinic.local")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].patientCode").value("PAT-20261201-0002"));
    }

    @Test
    void createWalkInPatient_withoutEmail_returns201WithNullUserIdAndUniqueCode_AC2_TC03() throws Exception {
        String receptionistToken = accessTokenFor("reception@clinic.local");

        CreateWalkInPatientRequest request = new CreateWalkInPatientRequest(
                "Hoàng Minh Tuấn",
                "0912345678",
                LocalDate.of(1985, 9, 12),
                Gender.MALE,
                null,
                "12 Kim Mã, Ba Đình, Hà Nội",
                "Hoàng Thị Mai",
                "0912000111"
        );

        MvcResult result = mockMvc.perform(post("/api/v1/patients")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.patientCode").value(org.hamcrest.Matchers.startsWith("PAT-")))
                .andExpect(jsonPath("$.fullName").value("Hoàng Minh Tuấn"))
                .andExpect(jsonPath("$.phone").value("0912345678"))
                .andExpect(jsonPath("$.isWalkIn").value(true))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        Long createdId = json.get("id").asLong();
        createdPatientIds.add(createdId);

        Patient saved = patientRepository.findWithUserById(createdId).orElseThrow();
        assertThat(saved.getUser()).isNull();
        assertThat(saved.getPatientCode()).matches("^PAT-\\d{8}-\\d{4}$");
    }

    @Test
    void createWalkInPatient_withNewAndDuplicateEmail_handles201And409Conflict_E1() throws Exception {
        String receptionistToken = accessTokenFor("reception@clinic.local");

        // Email đã tồn tại (không phân biệt hoa thường) -> 409 Conflict (FR-PAT-02 E1)
        CreateWalkInPatientRequest duplicateEmailRequest = new CreateWalkInPatientRequest(
                "Khách trùng email",
                "0912345678",
                LocalDate.of(1991, 2, 14),
                Gender.FEMALE,
                "PATIENT1@clinic.local",
                null,
                null,
                null
        );

        mockMvc.perform(post("/api/v1/patients")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateEmailRequest)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_EXISTS"));

        // Email mới chưa tồn tại -> tạo thành công user PATIENT + patient
        String uniqueEmail = "walkin.new@clinic.local";
        createdUserEmails.add(uniqueEmail);
        CreateWalkInPatientRequest newEmailRequest = new CreateWalkInPatientRequest(
                "Đỗ Thị Hồng",
                "0919888777",
                LocalDate.of(1994, 7, 19),
                Gender.FEMALE,
                uniqueEmail,
                "Hà Nội",
                null,
                null
        );

        MvcResult result = mockMvc.perform(post("/api/v1/patients")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newEmailRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(uniqueEmail))
                .andExpect(jsonPath("$.isWalkIn").value(false))
                .andExpect(jsonPath("$.userId").isNumber())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        createdPatientIds.add(json.get("id").asLong());
    }

    @Test
    void updatePatientAdminInfo_asReceptionist_updatesPatientAndSyncsUsers_A1() throws Exception {
        String receptionistToken = accessTokenFor("reception@clinic.local");
        User patient2User = userRepository.findByEmailIgnoreCase("patient2@clinic.local").orElseThrow();
        Patient patient2 = patientRepository.findByUserId(patient2User.getId()).orElseThrow();

        UpdateAdminPatientRequest request = new UpdateAdminPatientRequest(
                "Trần Ngọc Linh (Cập nhật)",
                "0913999888",
                LocalDate.of(1996, 11, 22),
                Gender.FEMALE,
                "99 Trần Duy Hưng, Cầu Giấy, Hà Nội",
                null,
                null
        );

        mockMvc.perform(put("/api/v1/patients/{id}", patient2.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Trần Ngọc Linh (Cập nhật)"))
                .andExpect(jsonPath("$.phone").value("0913999888"))
                .andExpect(jsonPath("$.address").value("99 Trần Duy Hưng, Cầu Giấy, Hà Nội"));

        User syncedUser = userRepository.findByEmailIgnoreCase("patient2@clinic.local").orElseThrow();
        assertThat(syncedUser.getFullName()).isEqualTo("Trần Ngọc Linh (Cập nhật)");
        assertThat(syncedUser.getPhone()).isEqualTo("0913999888");
    }

    @Test
    void deleteAndDeactivatePatient_enforcesBR05() throws Exception {
        String adminToken = accessTokenFor("admin@clinic.local");
        String receptionistToken = accessTokenFor("reception@clinic.local");

        // 1. Bệnh nhân 1 đã có lịch khám & hồ sơ bệnh án trong V4 -> chặn xóa cứng 409 (BR-05)
        User patient1User = userRepository.findByEmailIgnoreCase("patient1@clinic.local").orElseThrow();
        Patient patient1 = patientRepository.findByUserId(patient1User.getId()).orElseThrow();

        mockMvc.perform(delete("/api/v1/patients/{id}", patient1.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PATIENT_HAS_CLINICAL_HISTORY"));

        // 2. Admin vô hiệu hóa tài khoản bệnh nhân 2 (soft deactivate theo BR-05, FR-PAT-02 A2)
        User patient2User = userRepository.findByEmailIgnoreCase("patient2@clinic.local").orElseThrow();
        Patient patient2 = patientRepository.findByUserId(patient2User.getId()).orElseThrow();

        mockMvc.perform(patch("/api/v1/patients/{id}/deactivate", patient2.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("INACTIVE"));

        // 3. Bệnh nhân walk-in mới tạo chưa có lịch khám -> Admin được phép xóa
        CreateWalkInPatientRequest tempWalkIn = new CreateWalkInPatientRequest(
                "Khách tạm xóa",
                "0912333444",
                LocalDate.of(1995, 3, 10),
                Gender.OTHER,
                null,
                null,
                null,
                null
        );
        MvcResult created = mockMvc.perform(post("/api/v1/patients")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tempWalkIn)))
                .andExpect(status().isCreated())
                .andReturn();
        Long tempId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(delete("/api/v1/patients/{id}", tempId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        assertThat(patientRepository.findById(tempId)).isEmpty();
    }

    @Test
    void accessControl_enforcesRBAC_andPreservesPatientsMeRoute_E2() throws Exception {
        String patientToken = accessTokenFor("patient1@clinic.local");
        String doctorToken = accessTokenFor("bs.nguyenvanan@clinic.local");
        String receptionistToken = accessTokenFor("reception@clinic.local");

        // Chưa đăng nhập -> 401
        mockMvc.perform(get("/api/v1/patients"))
                .andExpect(status().isUnauthorized());

        // PATIENT gọi GET /api/v1/patients -> 403 (FR-PAT-02 E2)
        mockMvc.perform(get("/api/v1/patients")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // PATIENT vẫn gọi GET /api/v1/patients/me bình thường (không xung đột route /{id})
        mockMvc.perform(get("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientCode").value("PAT-20261201-0001"));

        // DOCTOR không được tạo khách walk-in -> 403
        CreateWalkInPatientRequest walkIn = new CreateWalkInPatientRequest(
                "Bị chặn",
                "0912345678",
                LocalDate.of(1990, 1, 1),
                Gender.MALE,
                null,
                null,
                null,
                null
        );
        mockMvc.perform(post("/api/v1/patients")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(walkIn)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // RECEPTIONIST không được xóa / vô hiệu hóa tài khoản bệnh nhân (chỉ ADMIN) -> 403
        mockMvc.perform(delete("/api/v1/patients/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        mockMvc.perform(patch("/api/v1/patients/1/deactivate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + receptionistToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    private String accessTokenFor(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return jwtService.generateAccessToken(user);
    }
}
