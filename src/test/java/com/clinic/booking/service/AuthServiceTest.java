package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.auth.AuthResponse;
import com.clinic.booking.dto.auth.ChangePasswordRequest;
import com.clinic.booking.dto.auth.ForgotPasswordRequest;
import com.clinic.booking.dto.auth.LoginRequest;
import com.clinic.booking.dto.auth.MessageResponse;
import com.clinic.booking.dto.auth.RegisterRequest;
import com.clinic.booking.dto.auth.RegisterResponse;
import com.clinic.booking.dto.auth.ResetPasswordRequest;
import com.clinic.booking.entity.AuthProvider;
import com.clinic.booking.entity.PasswordResetToken;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.RefreshToken;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.repository.PasswordResetTokenRepository;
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
    private PasswordResetTokenRepository passwordResetTokenRepository;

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
                passwordResetTokenRepository,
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
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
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
        verify(userRepository).saveAndFlush(userCaptor.capture());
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

    @Test
    void tc08_changePassword_verifiesCurrentPasswordAndRevokesSessions() {
        User user = User.builder()
                .id(14L)
                .email("changepw@clinic.local")
                .passwordHash(passwordEncoder.encode("OldPass@123"))
                .fullName("Bệnh nhân E")
                .phone("0912345682")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        when(userRepository.findById(14L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        // Sai mật khẩu hiện tại -> 400
        assertThatThrownBy(() -> authService.changePassword(
                14L,
                new ChangePasswordRequest("Wrong@123", "NewPass@123", "NewPass@123"),
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_CURRENT_PASSWORD");
                });

        // Đổi mật khẩu thành công
        MessageResponse response = authService.changePassword(
                14L,
                new ChangePasswordRequest("OldPass@123", "NewPass@123", "NewPass@123"),
                "127.0.0.1"
        );
        assertThat(response.message()).isNotBlank();
        assertThat(passwordEncoder.matches("NewPass@123", user.getPasswordHash())).isTrue();
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(14L), any(LocalDateTime.class));
        verify(passwordResetTokenRepository).invalidateAllUnusedByUserId(eq(14L), any(LocalDateTime.class));
    }

    @Test
    void tc09_forgotAndResetPassword_enforces15MinuteExpiryAndSingleUse() {
        User user = User.builder()
                .id(15L)
                .email("reset@clinic.local")
                .passwordHash(passwordEncoder.encode("OldPass@123"))
                .fullName("Bệnh nhân F")
                .phone("0912345683")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        when(userRepository.findByEmailIgnoreCase("reset@clinic.local")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(passwordResetTokenRepository.save(any(PasswordResetToken.class))).thenAnswer(inv -> inv.getArgument(0));

        MessageResponse forgotResp = authService.forgotPassword(new ForgotPasswordRequest("reset@clinic.local"), "127.0.0.1");
        assertThat(forgotResp.message()).contains("Nếu email tồn tại");

        ArgumentCaptor<String> rawTokenCaptor = ArgumentCaptor.forClass(String.class);
        verify(authEmailService).sendPasswordResetEmail(eq("reset@clinic.local"), eq("Bệnh nhân F"), rawTokenCaptor.capture());
        String rawToken = rawTokenCaptor.getValue();

        ArgumentCaptor<PasswordResetToken> tokenCaptor = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(passwordResetTokenRepository).save(tokenCaptor.capture());
        PasswordResetToken savedToken = tokenCaptor.getValue();
        when(passwordResetTokenRepository.findByTokenHash(savedToken.getTokenHash())).thenReturn(Optional.of(savedToken));

        // Quá 15 phút -> 400 Bad Request, mật khẩu cũ không đổi (FR-AUTH-05 AC-2)
        mutableClock.advance(Duration.ofMinutes(16));
        assertThatThrownBy(() -> authService.resetPassword(
                new ResetPasswordRequest(rawToken, "NewPass@456", "NewPass@456"),
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_OR_EXPIRED_RESET_TOKEN");
                });
        assertThat(passwordEncoder.matches("OldPass@123", user.getPasswordHash())).isTrue();

        // Quay lại trong cửa sổ 15 phút -> đặt lại mật khẩu thành công và không dùng lại được lần 2 (AC-1)
        mutableClock.advance(Duration.ofMinutes(-10));
        authService.resetPassword(new ResetPasswordRequest(rawToken, "NewPass@456", "NewPass@456"), "127.0.0.1");
        assertThat(passwordEncoder.matches("NewPass@456", user.getPasswordHash())).isTrue();
        assertThat(savedToken.isUsed()).isTrue();

        assertThatThrownBy(() -> authService.resetPassword(
                new ResetPasswordRequest(rawToken, "Another@789", "Another@789"),
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void tc10_login_unknownEmailReturnsGeneric401AndRecordsNullActorAudit() {
        when(userRepository.findByEmailIgnoreCase("ghost@clinic.local")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("  GHOST@clinic.local ", "Clinic@123"), "10.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_CREDENTIALS");
                    assertThat(be.getMessage()).contains("Email hoặc mật khẩu không chính xác");
                });

        verify(systemAuditService).record(eq(null), eq("LOGIN_FAILED"), eq("USER"), eq(null), eq("10.0.0.1"), anyString());
    }

    @Test
    void tc11_refreshToken_rejectsBlankMalformedAccessTokenExpiredAndLockedUser() {
        User user = User.builder()
                .id(20L)
                .email("refresh@clinic.local")
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName("Bệnh nhân Refresh")
                .phone("0912345688")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        // Blank / malformed -> 401
        assertThatThrownBy(() -> authService.refreshToken("   ", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> authService.refreshToken("not.a.jwt", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        // Access token used as refresh token -> 401
        String accessToken = jwtService.generateAccessToken(user);
        assertThatThrownBy(() -> authService.refreshToken(accessToken, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        // Expired refresh token in DB -> 401
        String rawRefresh = jwtService.generateRefreshToken(user);
        String tokenHash = AuthService.sha256Hex(rawRefresh);
        RefreshToken expiredStored = RefreshToken.builder()
                .id(2L)
                .user(user)
                .tokenId(jwtService.extractTokenId(rawRefresh))
                .tokenHash(tokenHash)
                .expiresAt(LocalDateTime.now(mutableClock).minusMinutes(1))
                .revoked(false)
                .build();
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(expiredStored));

        assertThatThrownBy(() -> authService.refreshToken(rawRefresh, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        // Locked user -> revokes token and throws 401
        user.setLockedUntil(LocalDateTime.now(mutableClock).plusMinutes(10));
        RefreshToken validStored = RefreshToken.builder()
                .id(3L)
                .user(user)
                .tokenId(jwtService.extractTokenId(rawRefresh))
                .tokenHash(tokenHash)
                .expiresAt(LocalDateTime.now(mutableClock).plusDays(5))
                .revoked(false)
                .build();
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(validStored));

        assertThatThrownBy(() -> authService.refreshToken(rawRefresh, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThat(validStored.isRevoked()).isTrue();
    }

    @Test
    void tc12_logout_withoutRefreshTokenRevokesAllActiveTokensForAuthenticatedUser() {
        User user = User.builder()
                .id(21L)
                .email("logout.all@clinic.local")
                .passwordHash("hash")
                .fullName("Bệnh nhân Logout")
                .phone("0912345689")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();
        when(userRepository.findById(21L)).thenReturn(Optional.of(user));

        authService.logout(null, 21L, "127.0.0.1");

        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(21L), any(LocalDateTime.class));
        verify(systemAuditService).record(eq(user), eq("LOGOUT"), eq("REFRESH_TOKEN"), eq("21"), eq("127.0.0.1"), anyString());
    }

    @Test
    void tc13_changePassword_rejectsMismatchSamePasswordAndInactiveAccount() {
        User activeUser = User.builder()
                .id(22L)
                .email("cp.edge@clinic.local")
                .passwordHash(passwordEncoder.encode("OldPass@123"))
                .fullName("Bệnh nhân CP")
                .phone("0912345685")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        // Confirm password mismatch -> 400 PASSWORD_MISMATCH
        assertThatThrownBy(() -> authService.changePassword(
                22L,
                new ChangePasswordRequest("OldPass@123", "NewPass@123", "DiffPass@123"),
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("PASSWORD_MISMATCH"));

        // Same as current password -> 400 SAME_AS_CURRENT_PASSWORD (FR-AUTH-05 A1)
        when(userRepository.findById(22L)).thenReturn(Optional.of(activeUser));
        assertThatThrownBy(() -> authService.changePassword(
                22L,
                new ChangePasswordRequest("OldPass@123", "OldPass@123", "OldPass@123"),
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("SAME_AS_CURRENT_PASSWORD"));

        // Inactive user -> 403 ACCOUNT_INACTIVE
        activeUser.setStatus(UserStatus.INACTIVE);
        assertThatThrownBy(() -> authService.changePassword(
                22L,
                new ChangePasswordRequest("OldPass@123", "NewPass@123", "NewPass@123"),
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("ACCOUNT_INACTIVE");
                });
    }

    @Test
    void tc14_forgotPassword_doesNotLeakForUnknownOrInactiveAccount() {
        when(userRepository.findByEmailIgnoreCase("unknown@clinic.local")).thenReturn(Optional.empty());
        MessageResponse resp1 = authService.forgotPassword(new ForgotPasswordRequest("unknown@clinic.local"), "127.0.0.1");
        assertThat(resp1.message()).contains("Nếu email tồn tại");

        User inactive = User.builder()
                .id(23L)
                .email("inactive.forgot@clinic.local")
                .passwordHash("hash")
                .fullName("Inactive")
                .phone("0912345686")
                .role(Role.PATIENT)
                .status(UserStatus.INACTIVE)
                .build();
        when(userRepository.findByEmailIgnoreCase("inactive.forgot@clinic.local")).thenReturn(Optional.of(inactive));
        MessageResponse resp2 = authService.forgotPassword(new ForgotPasswordRequest("inactive.forgot@clinic.local"), "127.0.0.1");
        assertThat(resp2.message()).contains("Nếu email tồn tại");

        verify(passwordResetTokenRepository, never()).save(any());
        verify(authEmailService, never()).sendPasswordResetEmail(anyString(), anyString(), anyString());
    }

    @Test
    void tc15_oauth2Patient_enforcesEmailPresenceAndPatientOnlyAndAccountStatus() {
        assertThatThrownBy(() -> authService.authenticateOAuth2Patient(AuthProvider.GOOGLE, "g-1", "  ", "Name", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("OAUTH2_EMAIL_MISSING"));

        User staffDoctor = User.builder()
                .id(30L)
                .email("doctor.oauth@clinic.local")
                .passwordHash("hash")
                .fullName("BS OAuth")
                .phone("0912345687")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();
        when(userRepository.findByEmailIgnoreCase("doctor.oauth@clinic.local")).thenReturn(Optional.of(staffDoctor));

        assertThatThrownBy(() -> authService.authenticateOAuth2Patient(
                AuthProvider.GOOGLE, "g-2", "doctor.oauth@clinic.local", "BS OAuth", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("OAUTH2_PATIENT_ONLY");
                });

        User lockedPatient = User.builder()
                .id(31L)
                .email("locked.oauth@clinic.local")
                .passwordHash("hash")
                .fullName("PT Locked")
                .phone("0912345684")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .lockedUntil(LocalDateTime.now(mutableClock).plusMinutes(10))
                .build();
        when(userRepository.findByEmailIgnoreCase("locked.oauth@clinic.local")).thenReturn(Optional.of(lockedPatient));

        assertThatThrownBy(() -> authService.authenticateOAuth2Patient(
                AuthProvider.FACEBOOK, "fb-1", "locked.oauth@clinic.local", "PT Locked", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.LOCKED);
                    assertThat(be.getErrorCode()).isEqualTo("ACCOUNT_LOCKED");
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
