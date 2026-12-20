package com.clinic.booking.security;

import com.clinic.booking.dto.auth.AuthResponse;
import com.clinic.booking.entity.AuthProvider;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
@Transactional
class OAuth2AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Test
    void shouldExposeOAuth2ProvidersPublicly() throws Exception {
        mockMvc.perform(get("/api/v1/auth/oauth2/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("google"))
                .andExpect(jsonPath("$[0].authorizationUrl").value("/oauth2/authorization/google"))
                .andExpect(jsonPath("$[1].id").value("facebook"))
                .andExpect(jsonPath("$[1].authorizationUrl").value("/oauth2/authorization/facebook"));
    }

    @Test
    void shouldAutoRegisterAndIssueJwtForNewGooglePatient() {
        AuthResponse response = authService.authenticateOAuth2Patient(
                AuthProvider.GOOGLE,
                "google-sub-123456",
                "new.google.patient@gmail.com",
                "Nguyễn Văn Google",
                "127.0.0.1"
        );

        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.user().role()).isEqualTo(Role.PATIENT);
        assertThat(response.user().email()).isEqualTo("new.google.patient@gmail.com");

        User saved = userRepository.findByEmailIgnoreCase("new.google.patient@gmail.com").orElseThrow();
        assertThat(saved.getAuthProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(saved.getProviderId()).isEqualTo("google-sub-123456");
        assertThat(patientRepository.findByUserId(saved.getId())).isPresent();
    }

    @Test
    void shouldRejectOAuth2LoginForStaffAccounts() {
        assertThatThrownBy(() -> authService.authenticateOAuth2Patient(
                AuthProvider.FACEBOOK,
                "fb-admin-999",
                "admin@clinic.local",
                "Quản trị viên",
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException biz = (BusinessException) ex;
                    assertThat(biz.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(biz.getErrorCode()).isEqualTo("OAUTH2_PATIENT_ONLY");
                });
    }
}
