package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.auth.AuthResponse;
import com.clinic.booking.dto.auth.LoginRequest;
import com.clinic.booking.dto.auth.RegisterRequest;
import com.clinic.booking.dto.auth.RegisterResponse;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.RefreshToken;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.RefreshTokenRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtProperties;
import com.clinic.booking.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private SystemAuditService systemAuditService;

    @Mock
    private AuthEmailService authEmailService;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private MutableClock mutableClock;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(10);
        JwtProperties properties = new JwtProperties();
        properties.setSecret("unit-test-jwt-secret-key-at-least-32-bytes-long");
        properties.setAccessExpirationMs(1_800_000L);
        properties.setRefreshExpirationMs(604_800_000L);
        jwtService = new JwtService(properties);

        mutableClock = new MutableClock(Instant.parse("2026-12-14T01:00:00Z"), TimeConfig.CLINIC_ZONE);
        authService = new AuthService(
                userRepository,
                patientRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                systemAuditService,
                authEmailService,
                mutableClock
        );
    }

    @Test
    void tc01_registerPatient_createsUserAndPatientWithBcryptHash() {
        RegisterRequest request = new RegisterRequest(
                "Nguyễn Văn An",
                "AN.NGUYEN@Example.com",
                "0912345678",
                "Abc@12345",
                "Abc@12345",
                true
        );

        when(userRepository.existsByEmailIgnoreCase("an.nguyen@example.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(101L);
            return u;
        });
        when(patientRepository.countByPatientCodeStartingWith("PAT-20261214-")).thenReturn(0L);
        when(patientRepository.existsByPatientCode("PAT-20261214-0001")).thenReturn(false);
        when(patientRepository.save(any(Patient.class))).thenAnswer(inv -> {
            Patient p = inv.getArgument(0);
            p.setId(201L);
            return p;
        });

        RegisterResponse response = authService.register(request, "127.0.0.1");

        assertThat(response.userId()).isEqualTo(101L);
        assertThat(response.patientId()).isEqualTo(201L);
        assertThat(response.patientCode()).isEqualTo("PAT-20261214-0001");
        assertThat(response.email()).isEqualTo("an.nguyen@example.com");
        assertThat(response.role()).isEqualTo(Role.PATIENT);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertThat(userCaptor.getValue().getPasswordHash()).isNotEqualTo("Abc@12345");
        assertThat(passwordEncoder.matches("Abc@12345", userCaptor.getValue().getPasswordHash())).isTrue();

        verify(authEmailService).sendWelcomeEmail("an.nguyen@example.com", "Nguyễn Văn An", "PAT-20261214-0001");
        verify(systemAuditService).record(any(User.class), eq("REGISTER_PATIENT"), eq("USER"), eq("101"), eq("127.0.0.1"), anyString());
    }

    @Test
    void tc02_registerPatient_duplicateEmailThrows409Conflict() {
        RegisterRequest request = new RegisterRequest(
                "Nguyễn Văn An",
                "AN.NGUYEN@example.com",
                "0912345678",
                "Abc@12345",
                "Abc@12345",
                true
        );

        when(userRepository.existsByEmailIgnoreCase("an.nguyen@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("EMAIL_ALREADY_EXISTS");
                });

        verify(userRepository, never()).save(any());
    }

    @Test
    void tc03_registerPatient_passwordMismatchThrows400() {
        RegisterRequest request = new RegisterRequest(
                "Nguyễn Văn An",
                "an@example.com",
                "0912345678",
                "Abc@12345",
                "Abc@99999",
                true
        );

        assertThatThrownBy(() -> authService.register(request, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("PASSWORD_MISMATCH");
                });
    }

    @Test
    void tc04_login_locksAccountOnFifthConsecutiveFailureAndUnlocksAfter15Minutes() {
        User user = User.builder()
                .id(10L)
                .email("patient@clinic.local")
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName("Bệnh nhân A")
                .phone("0912345678")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(0)
                .build();

        when(userRepository.findByEmailIgnoreCase("patient@clinic.local")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        LoginRequest wrongPassword = new LoginRequest("patient@clinic.local", "Wrong@123");

        // 4 lần sai đầu tiên -> 401 Unauthorized
        for (int attempt = 1; attempt <= 4; attempt++) {
            assertThatThrownBy(() -> authService.login(wrongPassword, "127.0.0.1"))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
            assertThat(user.getFailedLoginAttempts()).isEqualTo(attempt);
            assertThat(user.getLockedUntil()).isNull();
            mutableClock.advance(Duration.ofMinutes(2));
        }

        // Lần sai thứ 5 trong vòng 15 phút -> 423 Locked và khóa 15 phút
        assertThatThrownBy(() -> authService.login(wrongPassword, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.LOCKED);
                    assertThat(be.getErrorCode()).isEqualTo("ACCOUNT_LOCKED");
                });
        assertThat(user.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(user.getLockedUntil()).isEqualTo(LocalDateTime.now(mutableClock).plusMinutes(15));

        // Lần thử thứ 6 dù đúng mật khẩu vẫn trả 423 Locked
        LoginRequest correctPassword = new LoginRequest("patient@clinic.local", "Clinic@123");
        mutableClock.advance(Duration.ofMinutes(5));
        assertThatThrownBy(() -> authService.login(correctPassword, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.LOCKED));

        // Sau khi hết 15 phút khóa -> đăng nhập thành công và reset bộ đếm
        mutableClock.advance(Duration.ofMinutes(11));
        AuthResponse response = authService.login(correctPassword, "127.0.0.1");

        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(1800L);
        assertThat(user.getFailedLoginAttempts()).isEqualTo(0);
        assertThat(user.getLockedUntil()).isNull();
        assertThat(user.getFirstFailedLoginAt()).isNull();
        assertThat(user.getLastLoginAt()).isNotNull();
    }

    @Test
    void tc05_login_resetsFailureWindowAfter15Minutes() {
        User user = User.builder()
                .id(11L)
                .email("window@clinic.local")
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName("Bệnh nhân B")
                .phone("0912345679")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(0)
                .build();

        when(userRepository.findByEmailIgnoreCase("window@clinic.local")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        LoginRequest wrong = new LoginRequest("window@clinic.local", "Wrong@123");
        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> authService.login(wrong, "127.0.0.1"))
                    .isInstanceOf(BusinessException.class);
        }
        assertThat(user.getFailedLoginAttempts()).isEqualTo(4);

        // Quá 15 phút kể từ lần sai đầu -> cửa sổ reset về 1, không khóa
        mutableClock.advance(Duration.ofMinutes(16));
        assertThatThrownBy(() -> authService.login(wrong, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        assertThat(user.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(user.getLockedUntil()).isNull();
    }

    @Test
    void tc06_login_inactiveAccountThrows403Forbidden() {
        User user = User.builder()
                .id(12L)
                .email("inactive@clinic.local")
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName("Bệnh nhân C")
                .phone("0912345680")
                .role(Role.PATIENT)
                .status(UserStatus.INACTIVE)
                .build();

        when(userRepository.findByEmailIgnoreCase("inactive@clinic.local")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("inactive@clinic.local", "Clinic@123"), "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCOUNT_INACTIVE");
                });
    }

    @Test
    void tc07_logout_revokesRefreshTokenAndBlocksSubsequentRefresh() {
        User user = User.builder()
                .id(13L)
                .email("logout@clinic.local")
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName("Bệnh nhân D")
                .phone("0912345681")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        String rawRefreshToken = jwtService.generateRefreshToken(user);
        String tokenHash = AuthService.sha256Hex(rawRefreshToken);
        RefreshToken stored = RefreshToken.builder()
                .id(1L)
                .user(user)
                .tokenId(jwtService.extractTokenId(rawRefreshToken))
                .tokenHash(tokenHash)
                .expiresAt(LocalDateTime.now(mutableClock).plusDays(7))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(stored));

        authService.logout(rawRefreshToken, user.getId(), "127.0.0.1");
        assertThat(stored.isRevoked()).isTrue();
        assertThat(stored.getRevokedAt()).isNotNull();

        assertThatThrownBy(() -> authService.refreshToken(rawRefreshToken, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_REFRESH_TOKEN");
                });
    }

    private static final class MutableClock extends Clock {
        private Instant current;
        private final ZoneId zone;

        private MutableClock(Instant initial, ZoneId zone) {
            this.current = initial;
            this.zone = zone;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(current, zone);
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
