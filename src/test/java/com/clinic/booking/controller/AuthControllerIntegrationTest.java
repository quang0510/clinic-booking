package com.clinic.booking.controller;

import com.clinic.booking.dto.auth.LoginRequest;
import com.clinic.booking.dto.auth.LogoutRequest;
import com.clinic.booking.dto.auth.RefreshTokenRequest;
import com.clinic.booking.dto.auth.RegisterRequest;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.RefreshTokenRepository;
import com.clinic.booking.repository.UserRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanupTestData() {
        jdbcTemplate.update("DELETE FROM system_audit_logs");
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM patients WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@test-auth.local')");
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE '%@test-auth.local'");
    }

    @Test
    void registerPatient_succeedsAndPreventsCaseInsensitiveDuplicateEmail() throws Exception {
        RegisterRequest request = new RegisterRequest(
                "Nguyễn Thành Công",
                "Cong.Nguyen@test-auth.local",
                "0912345678",
                "Abc@12345",
                "Abc@12345",
                true
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("cong.nguyen@test-auth.local"))
                .andExpect(jsonPath("$.role").value("PATIENT"))
                .andExpect(jsonPath("$.patientCode", startsWith("PAT-")));

        User savedUser = userRepository.findByEmailIgnoreCase("cong.nguyen@test-auth.local").orElseThrow();
        assertThat(passwordEncoder.matches("Abc@12345", savedUser.getPasswordHash())).isTrue();
        assertThat(patientRepository.findByUserId(savedUser.getId())).isPresent();

        // Đăng ký trùng email khác hoa/thường -> 409 Conflict (BR-01)
        RegisterRequest duplicate = new RegisterRequest(
                "Người khác",
                "CONG.NGUYEN@TEST-AUTH.LOCAL",
                "0987654321",
                "Abc@12345",
                "Abc@12345",
                true
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicate)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void registerPatient_invalidInputReturns400ValidationError() throws Exception {
        RegisterRequest invalid = new RegisterRequest(
                "A",
                "not-an-email",
                "12345",
                "weakpass",
                "weakpass",
                false
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty());
    }

    @Test
    void login_validDoctorSeedAccountReturnsTokensAndHttpOnlyCookie() throws Exception {
        LoginRequest request = new LoginRequest("bs.nguyenvanan@clinic.local", "Clinic@123");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("refresh_token=")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(1800))
                .andExpect(jsonPath("$.user.email").value("bs.nguyenvanan@clinic.local"))
                .andExpect(jsonPath("$.user.role").value("DOCTOR"));
    }

    @Test
    void login_fiveFailedAttemptsLocksAccountAndBlocksSixthEvenWithCorrectPassword() throws Exception {
        createTestUser("lockout@test-auth.local", "Clinic@123", UserStatus.ACTIVE);

        LoginRequest wrong = new LoginRequest("lockout@test-auth.local", "Wrong@123");

        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(wrong)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));
        }

        // Lần sai thứ 5 -> 423 Locked
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrong)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_LOCKED"));

        // Lần thử thứ 6 dù nhập đúng mật khẩu vẫn bị 423 Locked (FR-AUTH-02 AC-2)
        LoginRequest correct = new LoginRequest("lockout@test-auth.local", "Clinic@123");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(correct)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_LOCKED"));
    }

    @Test
    void login_inactiveAccountReturns403Forbidden() throws Exception {
        createTestUser("inactive@test-auth.local", "Clinic@123", UserStatus.INACTIVE);

        LoginRequest request = new LoginRequest("inactive@test-auth.local", "Clinic@123");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_INACTIVE"));
    }

    @Test
    void refreshAndLogout_rotatesRefreshTokenAndRevokesOnLogout() throws Exception {
        createTestUser("session@test-auth.local", "Clinic@123", UserStatus.ACTIVE);

        // 1. Login
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("session@test-auth.local", "Clinic@123"))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String refreshToken1 = loginJson.get("refreshToken").asText();

        // 2. Refresh -> nhận refreshToken2 mới
        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(refreshToken1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();

        JsonNode refreshJson = objectMapper.readTree(refreshResult.getResponse().getContentAsString());
        String accessToken2 = refreshJson.get("accessToken").asText();
        String refreshToken2 = refreshJson.get("refreshToken").asText();
        assertThat(refreshToken2).isNotEqualTo(refreshToken1);

        // refreshToken1 cũ đã bị thu hồi sau rotation -> 401
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(refreshToken1))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("INVALID_REFRESH_TOKEN"));

        // 3. Logout với refreshToken2 -> 204 No Content & xóa cookie
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LogoutRequest(refreshToken2))))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        // 4. Dùng lại refreshToken2 sau khi đăng xuất -> 401 Unauthorized (FR-AUTH-03 AC-1)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(refreshToken2))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("INVALID_REFRESH_TOKEN"));

        assertThat(refreshTokenRepository.count()).isEqualTo(2);
    }

    @Test
    void logout_withoutOrWithExpiredTokenStillReturns204Gracefully() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LogoutRequest("expired-or-invalid-token"))))
                .andExpect(status().isNoContent());
    }

    private User createTestUser(String email, String rawPassword, UserStatus status) {
        User user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .fullName("Người dùng Kiểm thử")
                .phone("0912345699")
                .role(Role.PATIENT)
                .status(status)
                .failedLoginAttempts(0)
                .build();
        return userRepository.save(user);
    }
}
