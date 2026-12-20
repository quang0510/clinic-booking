package com.clinic.booking.security;

import com.clinic.booking.dto.admin.CreateStaffUserRequest;
import com.clinic.booking.dto.admin.UpdateUserStatusRequest;
import com.clinic.booking.dto.auth.LoginRequest;
import com.clinic.booking.dto.auth.RefreshTokenRequest;
import com.clinic.booking.dto.auth.RegisterRequest;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class RbacFourRolesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanupTestData() {
        jdbcTemplate.update("DELETE FROM system_audit_logs");
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM patients WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@test-t15.local' OR email = 'test@clinic.vn')");
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE '%@test-t15.local' OR email = 'test@clinic.vn'");
    }

    // =========================================================================
    // TC-01 (FR-AUTH-01, BR-01, BR-02, BR-04)
    // =========================================================================

    @Test
    void tc01_srsRegisterPatientAndCaseInsensitiveDuplicateEmail() throws Exception {
        RegisterRequest first = new RegisterRequest(
                "Nguyễn Văn Kiểm Thử",
                "test@clinic.vn",
                "0912345678",
                "Clinic@2026",
                "Clinic@2026",
                true
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(first)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("test@clinic.vn"))
                .andExpect(jsonPath("$.role").value("PATIENT"))
                .andExpect(jsonPath("$.patientCode").isNotEmpty());

        User savedUser = userRepository.findByEmailIgnoreCase("test@clinic.vn").orElseThrow();
        assertThat(savedUser.getPasswordHash()).startsWith("$2a$10$");
        assertThat(passwordEncoder.matches("Clinic@2026", savedUser.getPasswordHash())).isTrue();
        assertThat(savedUser.getRole()).isEqualTo(Role.PATIENT);
        assertThat(patientRepository.findByUserId(savedUser.getId())).isPresent();

        // Lần 2 với email khác hoa/thường TEST@clinic.vn -> 409 Conflict (BR-01)
        RegisterRequest duplicate = new RegisterRequest(
                "Người đăng ký trùng",
                "TEST@clinic.vn",
                "0987654321",
                "Clinic@2026",
                "Clinic@2026",
                true
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicate)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_EXISTS"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Ab@1234",          // 7 ký tự (dưới biên 8)
            "lowercase@123",    // thiếu chữ hoa
            "UPPERCASE@123",    // thiếu chữ thường
            "NoDigits@Pass",    // thiếu chữ số
            "NoSpecial1234",    // thiếu ký tự đặc biệt
            "Aa1@5678901234567890123456789012345678901234567890123456789012345" // 65 ký tự (vượt biên 64)
    })
    void tc01_registerRejectsBoundaryWeakPasswordsPerBr02(String weakPassword) throws Exception {
        RegisterRequest request = new RegisterRequest(
                "Nguyễn Biên Mật Khẩu",
                "weak@test-t15.local",
                "0912345678",
                weakPassword,
                weakPassword,
                true
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
    }

    // =========================================================================
    // TC-02 (FR-AUTH-02, FR-AUTH-04, BR-03, BR-04)
    // =========================================================================

    @Test
    void tc02_srsFiveFailedAttemptsLockoutAndPatientJwtBlockedFromAdminApi() throws Exception {
        createUser("lock.tc02@test-t15.local", "Clinic@2026", Role.PATIENT);

        LoginRequest wrong = new LoginRequest("lock.tc02@test-t15.local", "Wrong@999");
        for (int attempt = 1; attempt <= 4; attempt++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(wrong)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));
        }

        // Lần sai thứ 5 -> 423 Locked (BR-03)
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrong)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_LOCKED"));

        // Lần thử thứ 6 dù đúng mật khẩu vẫn 423 Locked
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("lock.tc02@test-t15.local", "Clinic@2026"))))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_LOCKED"));

        // Dùng JWT của PATIENT gọi POST /api/v1/admin/users -> 403 Forbidden (TC-02, BR-04)
        String patientToken = tokenFor("patient1@clinic.local");
        CreateStaffUserRequest staffAttempt = new CreateStaffUserRequest(
                "Nhân sự trái phép",
                "illegal@test-t15.local",
                "0912345699",
                Role.RECEPTIONIST,
                "Clinic@2026"
        );
        mockMvc.perform(post("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(staffAttempt)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    // =========================================================================
    // Ma trận phân quyền RBAC 4 vai trò (PATIENT, DOCTOR, RECEPTIONIST, ADMIN)
    // =========================================================================

    @Test
    void rbacMatrix_publicEndpointsAccessibleByAnonymousAndAllFourRoles() throws Exception {
        List<String> publicEndpoints = List.of(
                "/api/v1/health",
                "/api/v1/specialties",
                "/api/v1/doctors",
                "/api/v1/auth/oauth2/providers"
        );
        List<String> roleTokens = List.of(
                tokenFor("patient1@clinic.local"),
                tokenFor("bs.nguyenvanan@clinic.local"),
                tokenFor("reception@clinic.local"),
                tokenFor("admin@clinic.local")
        );

        for (String endpoint : publicEndpoints) {
            mockMvc.perform(get(endpoint)).andExpect(status().isOk());
            for (String token : roleTokens) {
                mockMvc.perform(get(endpoint)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                        .andExpect(status().isOk());
            }
        }
    }

    @Test
    void rbacMatrix_patientOnlyEndpointsAndPatientDataIsolation() throws Exception {
        String patient1Token = tokenFor("patient1@clinic.local");
        String patient2Token = tokenFor("patient2@clinic.local");
        String doctorToken = tokenFor("bs.nguyenvanan@clinic.local");
        String receptionistToken = tokenFor("reception@clinic.local");
        String adminToken = tokenFor("admin@clinic.local");

        // Anonymous -> 401
        mockMvc.perform(get("/api/v1/patients/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        // PATIENT 1 chỉ xem được đúng hồ sơ của mình
        mockMvc.perform(get("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientCode").value("PAT-20261201-0001"))
                .andExpect(jsonPath("$.email").value("patient1@clinic.local"));

        // PATIENT 2 chỉ xem được đúng hồ sơ của mình
        mockMvc.perform(get("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientCode").value("PAT-20261201-0002"))
                .andExpect(jsonPath("$.email").value("patient2@clinic.local"));

        // Cách ly dữ liệu: PATIENT 1 không thể xem danh sách hoặc hồ sơ của PATIENT 2 -> 403
        User patient2User = userRepository.findByEmailIgnoreCase("patient2@clinic.local").orElseThrow();
        Patient patient2Profile = patientRepository.findByUserId(patient2User.getId()).orElseThrow();
        mockMvc.perform(get("/api/v1/patients/{id}", patient2Profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient1Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // DOCTOR, RECEPTIONIST, ADMIN gọi /api/v1/patients/me -> 403 Forbidden
        for (String nonPatientToken : List.of(doctorToken, receptionistToken, adminToken)) {
            mockMvc.perform(get("/api/v1/patients/me")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + nonPatientToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }
    }

    @Test
    void rbacMatrix_staffReadEndpoints_allowDoctorReceptionistAdminAndBlockPatientAndAnonymous() throws Exception {
        String patientToken = tokenFor("patient1@clinic.local");
        String doctorToken = tokenFor("bs.nguyenvanan@clinic.local");
        String receptionistToken = tokenFor("reception@clinic.local");
        String adminToken = tokenFor("admin@clinic.local");

        List<String> staffReadEndpoints = List.of(
                "/api/v1/patients",
                "/api/v1/schedules",
                "/api/v1/doctor-leaves"
        );

        for (String endpoint : staffReadEndpoints) {
            // Anonymous -> 401
            mockMvc.perform(get(endpoint))
                    .andExpect(status().isUnauthorized());

            // PATIENT -> 403
            mockMvc.perform(get(endpoint)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

            // DOCTOR, RECEPTIONIST, ADMIN -> 200
            for (String allowedToken : List.of(doctorToken, receptionistToken, adminToken)) {
                mockMvc.perform(get(endpoint)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + allowedToken))
                        .andExpect(status().isOk());
            }
        }
    }

    @Test
    void rbacMatrix_receptionistAndAdminWriteEndpoints_blockPatientAndDoctor() throws Exception {
        String patientToken = tokenFor("patient1@clinic.local");
        String doctorToken = tokenFor("bs.nguyenvanan@clinic.local");
        String receptionistToken = tokenFor("reception@clinic.local");
        String adminToken = tokenFor("admin@clinic.local");

        // Payload hợp lệ về @Valid để chắc chắn Spring Security @PreAuthorize được thực thi trước
        String validWalkInPayload = """
                {
                  "fullName": "Khách Kiểm Thử RBAC",
                  "phone": "0912345678",
                  "email": "patient1@clinic.local",
                  "dateOfBirth": "1995-05-10",
                  "gender": "MALE"
                }
                """;
        String validSchedulePayload = """
                {
                  "doctorId": 999999,
                  "mode": "SINGLE",
                  "workDate": "2027-01-15",
                  "startTime": "08:00",
                  "endTime": "12:00",
                  "slotDurationMinutes": 30,
                  "maxPatientsPerSlot": 1
                }
                """;

        // 1. POST /api/v1/patients
        mockMvc.perform(post("/api/v1/patients")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validWalkInPayload))
                .andExpect(status().isUnauthorized());

        for (String blockedToken : List.of(patientToken, doctorToken)) {
            mockMvc.perform(post("/api/v1/patients")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + blockedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validWalkInPayload))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }

        for (String allowedToken : List.of(receptionistToken, adminToken)) {
            mockMvc.perform(post("/api/v1/patients")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + allowedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validWalkInPayload))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_EXISTS"));
        }

        // 2. POST /api/v1/schedules
        mockMvc.perform(post("/api/v1/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validSchedulePayload))
                .andExpect(status().isUnauthorized());

        for (String blockedToken : List.of(patientToken, doctorToken)) {
            mockMvc.perform(post("/api/v1/schedules")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + blockedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validSchedulePayload))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }

        for (String allowedToken : List.of(receptionistToken, adminToken)) {
            mockMvc.perform(post("/api/v1/schedules")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + allowedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validSchedulePayload))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void rbacMatrix_leaveCreationAndAdminOnlyApproval() throws Exception {
        String patientToken = tokenFor("patient1@clinic.local");
        String doctorToken = tokenFor("bs.nguyenvanan@clinic.local");
        String receptionistToken = tokenFor("reception@clinic.local");
        String adminToken = tokenFor("admin@clinic.local");

        // Payload hợp lệ @Valid (endDateTime < startDateTime sẽ chạm lỗi nghiệp vụ 400 sau khi qua @PreAuthorize)
        String validLeavePayload = """
                {
                  "doctorId": 1,
                  "leaveType": "PLANNED",
                  "startDateTime": "2027-01-20T14:00:00",
                  "endDateTime": "2027-01-20T08:00:00",
                  "reason": "Kiểm thử phân quyền lịch nghỉ"
                }
                """;

        // POST /api/v1/doctor-leaves: chỉ DOCTOR, RECEPTIONIST, ADMIN được phép; PATIENT bị 403
        mockMvc.perform(post("/api/v1/doctor-leaves")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validLeavePayload))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/doctor-leaves")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validLeavePayload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        for (String allowedToken : List.of(doctorToken, receptionistToken, adminToken)) {
            mockMvc.perform(post("/api/v1/doctor-leaves")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + allowedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validLeavePayload))
                    .andExpect(status().isBadRequest());
        }

        // PATCH /api/v1/doctor-leaves/{id}/approve: chỉ ADMIN được phép
        mockMvc.perform(patch("/api/v1/doctor-leaves/999999/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        for (String blockedToken : List.of(patientToken, doctorToken, receptionistToken)) {
            mockMvc.perform(patch("/api/v1/doctor-leaves/999999/approve")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + blockedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }

        mockMvc.perform(patch("/api/v1/doctor-leaves/999999/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rbacMatrix_adminOnlyEndpoints_allowOnlyAdminAndBlockOtherThreeRoles() throws Exception {
        String patientToken = tokenFor("patient1@clinic.local");
        String doctorToken = tokenFor("bs.nguyenvanan@clinic.local");
        String receptionistToken = tokenFor("reception@clinic.local");
        String adminToken = tokenFor("admin@clinic.local");
        List<String> nonAdminTokens = List.of(patientToken, doctorToken, receptionistToken);

        List<String> adminGetEndpoints = List.of(
                "/api/v1/admin/users",
                "/api/v1/admin/specialties",
                "/api/v1/admin/doctors"
        );
        for (String endpoint : adminGetEndpoints) {
            mockMvc.perform(get(endpoint)).andExpect(status().isUnauthorized());
            for (String blocked : nonAdminTokens) {
                mockMvc.perform(get(endpoint)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + blocked))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
            }
            mockMvc.perform(get(endpoint)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                    .andExpect(status().isOk());
        }

        // POST /api/v1/specialties & DELETE /api/v1/patients/{id} -> chỉ ADMIN
        String validSpecialtyPayload = """
                {
                  "code": "INTERNAL_MEDICINE",
                  "name": "Nội tổng quát RBAC",
                  "description": "Mô tả chuyên khoa kiểm thử phân quyền ADMIN"
                }
                """;
        mockMvc.perform(post("/api/v1/specialties")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validSpecialtyPayload))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/patients/999999"))
                .andExpect(status().isUnauthorized());

        for (String blocked : nonAdminTokens) {
            mockMvc.perform(post("/api/v1/specialties")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + blocked)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validSpecialtyPayload))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

            mockMvc.perform(delete("/api/v1/patients/999999")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + blocked))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }

        mockMvc.perform(post("/api/v1/specialties")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validSpecialtyPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SPECIALTY_CODE_EXISTS"));
        mockMvc.perform(delete("/api/v1/patients/999999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    // =========================================================================
    // Bảo mật JWT & Cookie Session
    // =========================================================================

    @Test
    void sessionSecurity_cookieRefreshAndLogout_andTokenMisuseRejection() throws Exception {
        createUser("cookie.t15@test-t15.local", "Clinic@2026", Role.PATIENT);

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("cookie.t15@test-t15.local", "Clinic@2026"))))
                .andExpect(status().isOk())
                .andReturn();

        String setCookieHeader = loginResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookieHeader).isNotBlank().contains("refresh_token=").contains("HttpOnly");
        String refreshCookieValue = extractCookieValue(setCookieHeader, "refresh_token");

        // Làm mới token chỉ bằng HttpOnly cookie (không truyền JSON body)
        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", refreshCookieValue)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();

        String newRefreshCookie = extractCookieValue(
                refreshResult.getResponse().getHeader(HttpHeaders.SET_COOKIE),
                "refresh_token"
        );
        assertThat(newRefreshCookie).isNotEqualTo(refreshCookieValue);

        // Đăng xuất chỉ bằng cookie mới -> 204
        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(new Cookie("refresh_token", newRefreshCookie)))
                .andExpect(status().isNoContent());

        // Dùng lại cookie đã đăng xuất -> 401
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", newRefreshCookie)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("INVALID_REFRESH_TOKEN"));

        // Dùng Refresh Token của ADMIN làm Bearer token gọi API quản trị -> 401
        User admin = userRepository.findByEmailIgnoreCase("admin@clinic.local").orElseThrow();
        String adminRefreshToken = jwtService.generateRefreshToken(admin);
        mockMvc.perform(get("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminRefreshToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        // Dùng Access Token bị sửa chữ ký -> 401
        String adminAccessToken = jwtService.generateAccessToken(admin);
        String tampered = adminAccessToken.substring(0, adminAccessToken.length() - 3) + "xyz";
        mockMvc.perform(get("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    void sessionSecurity_adminLockingUserImmediatelyBlocksExistingAccessAndRefreshTokens() throws Exception {
        User tempDoctor = createUser("dr.lock.t15@test-t15.local", "Clinic@2026", Role.DOCTOR);
        String adminToken = tokenFor("admin@clinic.local");

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("dr.lock.t15@test-t15.local", "Clinic@2026"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String doctorAccessToken = json.get("accessToken").asText();
        String doctorRefreshToken = json.get("refreshToken").asText();

        // Trước khi khóa: Access token hoạt động bình thường
        mockMvc.perform(get("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorAccessToken))
                .andExpect(status().isOk());

        // Admin khóa tài khoản bác sĩ -> INACTIVE
        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", tempDoctor.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(UserStatus.INACTIVE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        // Sau khi khóa: Access token cũ lập tức bị JwtAuthenticationFilter từ chối (401)
        mockMvc.perform(get("/api/v1/schedules")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorAccessToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        // Và Refresh token cũ bị từ chối với 403 ACCOUNT_INACTIVE (FR-AUTH-04 AC-2)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(doctorRefreshToken))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_INACTIVE"));
    }

    private String tokenFor(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return jwtService.generateAccessToken(user);
    }

    private User createUser(String email, String rawPassword, Role role) {
        return userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .fullName("Tài khoản Kiểm thử T15")
                .phone("0912345691")
                .role(role)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(0)
                .build());
    }

    private String extractCookieValue(String setCookieHeader, String cookieName) {
        String prefix = cookieName + "=";
        int start = setCookieHeader.indexOf(prefix);
        assertThat(start).isGreaterThanOrEqualTo(0);
        int valueStart = start + prefix.length();
        int end = setCookieHeader.indexOf(';', valueStart);
        return end > 0 ? setCookieHeader.substring(valueStart, end) : setCookieHeader.substring(valueStart);
    }
}
