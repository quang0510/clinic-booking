package com.clinic.booking.controller;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.admin.CreateStaffUserRequest;
import com.clinic.booking.dto.admin.UpdateUserRoleRequest;
import com.clinic.booking.dto.admin.UpdateUserStatusRequest;
import com.clinic.booking.dto.auth.ChangePasswordRequest;
import com.clinic.booking.dto.auth.ForgotPasswordRequest;
import com.clinic.booking.dto.auth.LoginRequest;
import com.clinic.booking.dto.auth.RefreshTokenRequest;
import com.clinic.booking.dto.auth.ResetPasswordRequest;
import com.clinic.booking.entity.PasswordResetToken;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.PasswordResetTokenRepository;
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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AdminUserControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanupTestData() {
        jdbcTemplate.update("DELETE FROM system_audit_logs");
        jdbcTemplate.update("DELETE FROM password_reset_tokens");
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE '%@test-t08.local'");
    }

    @Test
    void adminCreatesReceptionist_canLoginAndIsBlockedFromAdminApi() throws Exception {
        String adminToken = accessTokenFor("admin@clinic.local");

        CreateStaffUserRequest createRequest = new CreateStaffUserRequest(
                "Nguyễn Lễ Tân Mới",
                "rc.new@test-t08.local",
                "0912345601",
                Role.RECEPTIONIST,
                "Staff@12345"
        );

        mockMvc.perform(post("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("rc.new@test-t08.local"))
                .andExpect(jsonPath("$.role").value("RECEPTIONIST"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        // Tài khoản Lễ tân vừa tạo đăng nhập thành công (FR-AUTH-04 AC-1)
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("rc.new@test-t08.local", "Staff@12345"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("RECEPTIONIST"))
                .andReturn();

        String rcToken = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .get("accessToken").asText();

        // Lễ tân bị chặn 403 Forbidden khi truy cập API quản trị của Admin (FR-AUTH-04 AC-1 & E2)
        mockMvc.perform(get("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rcToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    @Test
    void adminCannotLockSelf_andCannotCreatePatientAsStaff() throws Exception {
        User admin = userRepository.findByEmailIgnoreCase("admin@clinic.local").orElseThrow();
        String adminToken = jwtService.generateAccessToken(admin);

        // E1: Admin tự khóa chính mình -> 400 Bad Request
        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", admin.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(UserStatus.INACTIVE))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANNOT_LOCK_SELF"));

        // BR-04: Không thể tạo vai trò PATIENT qua API tạo nhân sự
        CreateStaffUserRequest patientAttempt = new CreateStaffUserRequest(
                "Bệnh nhân",
                "pt.invalid@test-t08.local",
                "0912345602",
                Role.PATIENT,
                "Staff@12345"
        );
        mockMvc.perform(post("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patientAttempt)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STAFF_ROLE"));
    }

    @Test
    void adminLocksDoctor_blocksRefreshAndLoginWith403Forbidden() throws Exception {
        User doctor = createUser("dr.lock@test-t08.local", "Doctor@123", Role.DOCTOR);
        String adminToken = accessTokenFor("admin@clinic.local");

        // Bác sĩ đăng nhập lấy refreshToken
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("dr.lock@test-t08.local", "Doctor@123"))))
                .andExpect(status().isOk())
                .andReturn();
        String refreshToken = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .get("refreshToken").asText();

        // Admin khóa tài khoản bác sĩ
        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", doctor.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(UserStatus.INACTIVE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        // FR-AUTH-04 AC-2: Bác sĩ thử làm mới phiên -> 403 Forbidden
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(refreshToken))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_INACTIVE"));

        // FR-AUTH-04 AC-2: Bác sĩ thử đăng nhập lại -> 403 Forbidden
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("dr.lock@test-t08.local", "Doctor@123"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_INACTIVE"));

        // Admin mở khóa lại -> Bác sĩ đăng nhập lại bình thường
        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", doctor.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(UserStatus.ACTIVE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("dr.lock@test-t08.local", "Doctor@123"))))
                .andExpect(status().isOk());
    }

    @Test
    void adminListsFiltersAndUpdatesUserRole() throws Exception {
        User staff = createUser("staff.filter@test-t08.local", "Staff@123", Role.RECEPTIONIST);
        String adminToken = accessTokenFor("admin@clinic.local");

        mockMvc.perform(get("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("role", "RECEPTIONIST")
                        .param("status", "ACTIVE")
                        .param("keyword", "staff.filter"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].email").value("staff.filter@test-t08.local"));

        mockMvc.perform(patch("/api/v1/admin/users/{id}/role", staff.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserRoleRequest(Role.DOCTOR))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DOCTOR"));
    }

    @Test
    void changePassword_requiresAuthAndRevokesOldSessions() throws Exception {
        createUser("changepw@test-t08.local", "OldPass@123", Role.PATIENT);

        // Không có JWT -> 401 Unauthorized
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ChangePasswordRequest("OldPass@123", "NewPass@123", "NewPass@123"))))
                .andExpect(status().isUnauthorized());

        // Đăng nhập lấy access + refresh token
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("changepw@test-t08.local", "OldPass@123"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        String accessToken = loginJson.get("accessToken").asText();
        String oldRefreshToken = loginJson.get("refreshToken").asText();

        // Sai mật khẩu hiện tại -> 400 Bad Request
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ChangePasswordRequest("Wrong@123", "NewPass@123", "NewPass@123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_CURRENT_PASSWORD"));

        // Đổi mật khẩu thành công -> 200 OK
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ChangePasswordRequest("OldPass@123", "NewPass@123", "NewPass@123"))))
                .andExpect(status().isOk());

        // Refresh token cũ bị thu hồi -> 401
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(oldRefreshToken))))
                .andExpect(status().isUnauthorized());

        // Đăng nhập bằng mật khẩu mới thành công
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("changepw@test-t08.local", "NewPass@123"))))
                .andExpect(status().isOk());
    }

    @Test
    void forgotAndResetPassword_endToEndFlow() throws Exception {
        User user = createUser("forgot@test-t08.local", "OldPass@123", Role.PATIENT);

        // Email không tồn tại vẫn trả 200 với thông báo chung (tránh lộ tài khoản)
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ForgotPasswordRequest("unknown@test-t08.local"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").isNotEmpty());

        // Email tồn tại -> tạo token trong DB
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ForgotPasswordRequest("forgot@test-t08.local"))))
                .andExpect(status().isOk());
        assertThat(passwordResetTokenRepository.count()).isEqualTo(1);

        // Chèn 1 token biết trước raw value để kiểm thử endpoint reset-password (FR-AUTH-05 AC-1)
        String rawToken = "valid-reset-token-for-integration-test-256bit";
        passwordResetTokenRepository.save(PasswordResetToken.builder()
                .user(user)
                .tokenHash(sha256Hex(rawToken))
                .expiresAt(LocalDateTime.now(TimeConfig.CLINIC_ZONE).plusMinutes(15))
                .used(false)
                .build());

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ResetPasswordRequest(rawToken, "Reset@98765", "Reset@98765"))))
                .andExpect(status().isOk());

        // Dùng lại token lần 2 -> 400 Bad Request
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ResetPasswordRequest(rawToken, "Reset@11111", "Reset@11111"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_OR_EXPIRED_RESET_TOKEN"));

        // Đăng nhập bằng mật khẩu mới thành công
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("forgot@test-t08.local", "Reset@98765"))))
                .andExpect(status().isOk());
    }

    private String accessTokenFor(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return jwtService.generateAccessToken(user);
    }

    private User createUser(String email, String rawPassword, Role role) {
        return userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .fullName("Nhân sự Kiểm thử")
                .phone("0912345690")
                .role(role)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(0)
                .build());
    }

    private String sha256Hex(String value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
