package com.clinic.booking.security;

import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
@Import(JwtAuthenticationFilterIntegrationTest.TestSecurityControllerConfig.class)
class JwtAuthenticationFilterIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @TestConfiguration
    static class TestSecurityControllerConfig {

        @RestController
        @RequestMapping("/api/v1/test-security")
        static class TestSecurityController {

            @GetMapping("/me")
            Map<String, Object> me(@AuthenticationPrincipal ClinicUserDetails principal) {
                return Map.of(
                        "userId", principal.getId(),
                        "email", principal.getEmail(),
                        "role", principal.getRole().name()
                );
            }

            @GetMapping("/admin")
            @PreAuthorize("hasRole('ADMIN')")
            Map<String, String> adminOnly() {
                return Map.of("access", "GRANTED");
            }
        }
    }

    @Test
    void shouldLoadSeededUserEntityCaseInsensitively() {
        User admin = userRepository.findByEmailIgnoreCase("ADMIN@CLINIC.LOCAL").orElseThrow();

        assertThat(admin.getId()).isNotNull();
        assertThat(admin.getEmail()).isEqualTo("admin@clinic.local");
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(admin.isActive()).isTrue();
    }

    @Test
    void shouldReturn401JsonWhenMissingAuthorizationHeader() throws Exception {
        mockMvc.perform(get("/api/v1/test-security/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.path").value("/api/v1/test-security/me"));
    }

    @Test
    void shouldAuthenticateProtectedEndpointWithValidAccessToken() throws Exception {
        User patient = userRepository.findByEmailIgnoreCase("patient1@clinic.local").orElseThrow();
        String accessToken = jwtService.generateAccessToken(patient);

        mockMvc.perform(get("/api/v1/test-security/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("patient1@clinic.local"))
                .andExpect(jsonPath("$.role").value("PATIENT"));
    }

    @Test
    void shouldRejectRefreshTokenOnProtectedEndpoint() throws Exception {
        User patient = userRepository.findByEmailIgnoreCase("patient1@clinic.local").orElseThrow();
        String refreshToken = jwtService.generateRefreshToken(patient);

        mockMvc.perform(get("/api/v1/test-security/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    void shouldRejectMalformedBearerTokenOnProtectedEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/test-security/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    void shouldEnforceRoleBasedAccessControlWithJwt() throws Exception {
        User patient = userRepository.findByEmailIgnoreCase("patient1@clinic.local").orElseThrow();
        User admin = userRepository.findByEmailIgnoreCase("admin@clinic.local").orElseThrow();

        mockMvc.perform(get("/api/v1/test-security/admin")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateAccessToken(patient)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/test-security/admin")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateAccessToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access").value("GRANTED"));
    }

    @Test
    @Transactional
    void shouldRejectAccessTokenOfInactiveOrLockedUser() throws Exception {
        User inactiveUser = userRepository.save(User.builder()
                .email("inactive.test@clinic.local")
                .passwordHash("$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu")
                .fullName("Inactive User")
                .phone("0919000001")
                .role(Role.PATIENT)
                .status(UserStatus.INACTIVE)
                .build());

        User lockedUser = userRepository.save(User.builder()
                .email("locked.test@clinic.local")
                .passwordHash("$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu")
                .fullName("Locked User")
                .phone("0919000002")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(5)
                .lockedUntil(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMinutes(15))
                .build());

        mockMvc.perform(get("/api/v1/test-security/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateAccessToken(inactiveUser)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/test-security/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateAccessToken(lockedUser)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    void shouldKeepPublicHealthEndpointAccessibleEvenWithInvalidBearerHeader() throws Exception {
        mockMvc.perform(get("/api/v1/health")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer broken-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
