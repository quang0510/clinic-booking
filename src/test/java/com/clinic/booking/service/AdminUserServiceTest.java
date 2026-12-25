package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.admin.AdminUserResponse;
import com.clinic.booking.dto.admin.CreateStaffUserRequest;
import com.clinic.booking.dto.admin.UpdateUserRoleRequest;
import com.clinic.booking.dto.admin.UpdateUserStatusRequest;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.RefreshTokenRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    private static final Pattern BR02_STRONG_PASSWORD =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,64}$");

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private SystemAuditService systemAuditService;

    @Mock
    private AuthEmailService authEmailService;

    private PasswordEncoder passwordEncoder;
    private Clock fixedClock;
    private AdminUserService adminUserService;

    private User adminActor;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(10);
        fixedClock = Clock.fixed(Instant.parse("2026-12-20T02:00:00Z"), TimeConfig.CLINIC_ZONE);
        adminUserService = new AdminUserService(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                systemAuditService,
                authEmailService,
                fixedClock
        );

        adminActor = User.builder()
                .id(1L)
                .email("admin@clinic.local")
                .passwordHash(passwordEncoder.encode("Clinic@123"))
                .fullName("Quản trị viên Hệ thống")
                .phone("0901000001")
                .role(Role.ADMIN)
                .status(UserStatus.ACTIVE)
                .build();
    }

    @Test
    void listUsers_normalizesKeywordAndMapsPageResponse() {
        Pageable pageable = PageRequest.of(0, 10);
        User receptionist = User.builder()
                .id(20L)
                .email("letan@clinic.local")
                .passwordHash("$2a$10$secretHashMustNeverLeak")
                .fullName("Trần Lễ Tân")
                .phone("0903000001")
                .role(Role.RECEPTIONIST)
                .status(UserStatus.ACTIVE)
                .build();

        when(userRepository.searchUsers(Role.RECEPTIONIST, UserStatus.ACTIVE, "%letan%", pageable))
                .thenReturn(new PageImpl<>(List.of(receptionist), pageable, 1));

        PageResponse<AdminUserResponse> result = adminUserService.listUsers(
                Role.RECEPTIONIST,
                UserStatus.ACTIVE,
                "  LeTan  ",
                pageable
        );

        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).email()).isEqualTo("letan@clinic.local");
        assertThat(result.content().get(0).role()).isEqualTo(Role.RECEPTIONIST);

        when(userRepository.searchUsers(null, null, null, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));
        PageResponse<AdminUserResponse> blankKeywordResult = adminUserService.listUsers(null, null, "   ", pageable);
        assertThat(blankKeywordResult.content()).isEmpty();
        verify(userRepository).searchUsers(null, null, null, pageable);
    }

    @Test
    void getUserById_returnsUserOrThrows404() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminActor));
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        AdminUserResponse found = adminUserService.getUserById(1L);
        assertThat(found.id()).isEqualTo(1L);
        assertThat(found.email()).isEqualTo("admin@clinic.local");

        assertThatThrownBy(() -> adminUserService.getUserById(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createStaffUser_withExplicitStrongPassword_savesBcryptHashAndRecordsAudit() {
        CreateStaffUserRequest request = new CreateStaffUserRequest(
                "  Bác sĩ Nguyễn Minh  ",
                "  BS.Minh@Clinic.LOCAL ",
                " 0912345678 ",
                Role.DOCTOR,
                "Clinic@2026"
        );

        when(userRepository.existsByEmailIgnoreCase("bs.minh@clinic.local")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(55L);
            return u;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminActor));

        AdminUserResponse response = adminUserService.createStaffUser(request, 1L, "127.0.0.1");

        assertThat(response.id()).isEqualTo(55L);
        assertThat(response.email()).isEqualTo("bs.minh@clinic.local");
        assertThat(response.fullName()).isEqualTo("Bác sĩ Nguyễn Minh");
        assertThat(response.role()).isEqualTo(Role.DOCTOR);
        assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        assertThat(userCaptor.getValue().getPasswordHash()).isNotEqualTo("Clinic@2026");
        assertThat(passwordEncoder.matches("Clinic@2026", userCaptor.getValue().getPasswordHash())).isTrue();

        verify(authEmailService).sendStaffAccountCreatedEmail(
                eq("bs.minh@clinic.local"),
                eq("Bác sĩ Nguyễn Minh"),
                eq(Role.DOCTOR),
                isNull()
        );
        verify(systemAuditService).record(
                eq(adminActor),
                eq("ADMIN_CREATE_USER"),
                eq("USER"),
                eq("55"),
                eq("127.0.0.1"),
                anyString()
        );
    }

    @Test
    void createStaffUser_withBlankPassword_autoGeneratesStrongBr02TemporaryPassword() {
        CreateStaffUserRequest request = new CreateStaffUserRequest(
                "Lễ tân Tự Sinh",
                "letan.auto@clinic.local",
                "0912345679",
                Role.RECEPTIONIST,
                "   "
        );

        when(userRepository.existsByEmailIgnoreCase("letan.auto@clinic.local")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(56L);
            return u;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminActor));

        adminUserService.createStaffUser(request, 1L, "127.0.0.1");

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());

        ArgumentCaptor<String> tempPasswordCaptor = ArgumentCaptor.forClass(String.class);
        verify(authEmailService).sendStaffAccountCreatedEmail(
                eq("letan.auto@clinic.local"),
                eq("Lễ tân Tự Sinh"),
                eq(Role.RECEPTIONIST),
                tempPasswordCaptor.capture()
        );

        String generatedTempPassword = tempPasswordCaptor.getValue();
        assertThat(generatedTempPassword).isNotBlank();
        assertThat(BR02_STRONG_PASSWORD.matcher(generatedTempPassword).matches()).isTrue();
        assertThat(passwordEncoder.matches(generatedTempPassword, userCaptor.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void createStaffUser_rejectsPatientRolePerBr04() {
        CreateStaffUserRequest request = new CreateStaffUserRequest(
                "Bệnh nhân",
                "pt@clinic.local",
                "0912345678",
                Role.PATIENT,
                "Clinic@2026"
        );

        assertThatThrownBy(() -> adminUserService.createStaffUser(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_STAFF_ROLE");
                });

        verify(userRepository, never()).save(any());
    }

    @Test
    void createStaffUser_rejectsDuplicateEmailPerBr01() {
        CreateStaffUserRequest request = new CreateStaffUserRequest(
                "Lễ tân Trùng",
                "ADMIN@clinic.local",
                "0912345678",
                Role.RECEPTIONIST,
                "Clinic@2026"
        );
        when(userRepository.existsByEmailIgnoreCase("admin@clinic.local")).thenReturn(true);

        assertThatThrownBy(() -> adminUserService.createStaffUser(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("EMAIL_ALREADY_EXISTS");
                });

        verify(userRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Ab@1234",          // 7 chars (< 8)
            "lowercase@123",    // missing uppercase
            "UPPERCASE@123",    // missing lowercase
            "NoDigits@Pass",    // missing digit
            "NoSpecial1234",    // missing special char
            "Aa1@5678901234567890123456789012345678901234567890123456789012345" // 65 chars (> 64)
    })
    void createStaffUser_rejectsWeakPasswordsPerBr02(String weakPassword) {
        CreateStaffUserRequest request = new CreateStaffUserRequest(
                "Nhân sự",
                "staff@clinic.local",
                "0912345678",
                Role.RECEPTIONIST,
                weakPassword
        );
        when(userRepository.existsByEmailIgnoreCase("staff@clinic.local")).thenReturn(false);

        assertThatThrownBy(() -> adminUserService.createStaffUser(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("WEAK_PASSWORD");
                });

        verify(userRepository, never()).save(any());
    }

    @Test
    void updateUserStatus_preventsSelfLock_andRevokesTokensWhenLockingOther() {
        // FR-AUTH-04 E1: Admin tự khóa chính mình -> 400 CANNOT_LOCK_SELF
        assertThatThrownBy(() -> adminUserService.updateUserStatus(
                1L,
                new UpdateUserStatusRequest(UserStatus.INACTIVE),
                1L,
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("CANNOT_LOCK_SELF");
                });

        User doctor = User.builder()
                .id(10L)
                .email("bs.test@clinic.local")
                .passwordHash("hash")
                .fullName("BS Test")
                .phone("0912345678")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(5)
                .lockedUntil(LocalDateTime.now(fixedClock).plusMinutes(15))
                .firstFailedLoginAt(LocalDateTime.now(fixedClock).minusMinutes(5))
                .build();

        when(userRepository.findById(10L)).thenReturn(Optional.of(doctor));
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminActor));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        // Khóa tài khoản -> INACTIVE & thu hồi toàn bộ refresh token
        AdminUserResponse locked = adminUserService.updateUserStatus(
                10L,
                new UpdateUserStatusRequest(UserStatus.INACTIVE),
                1L,
                "127.0.0.1"
        );
        assertThat(locked.status()).isEqualTo(UserStatus.INACTIVE);
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(10L), eq(LocalDateTime.now(fixedClock)));
        verify(systemAuditService).record(eq(adminActor), eq("ADMIN_LOCK_USER"), eq("USER"), eq("10"), eq("127.0.0.1"), anyString());

        // Mở khóa tài khoản -> ACTIVE & xóa lockout tạm thời
        AdminUserResponse unlocked = adminUserService.updateUserStatus(
                10L,
                new UpdateUserStatusRequest(UserStatus.ACTIVE),
                1L,
                "127.0.0.1"
        );
        assertThat(unlocked.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(doctor.getLockedUntil()).isNull();
        assertThat(doctor.getFailedLoginAttempts()).isEqualTo(0);
        assertThat(doctor.getFirstFailedLoginAt()).isNull();
        verify(systemAuditService).record(eq(adminActor), eq("ADMIN_UNLOCK_USER"), eq("USER"), eq("10"), eq("127.0.0.1"), anyString());
    }

    @Test
    void updateUserRole_enforcesGuardsAndRevokesTokens() {
        // Không được gán PATIENT qua API nhân sự (BR-04)
        assertThatThrownBy(() -> adminUserService.updateUserRole(
                10L,
                new UpdateUserRoleRequest(Role.PATIENT),
                1L,
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_STAFF_ROLE");
                });

        // Không được tự hạ quyền Admin đang sử dụng
        assertThatThrownBy(() -> adminUserService.updateUserRole(
                1L,
                new UpdateUserRoleRequest(Role.RECEPTIONIST),
                1L,
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("CANNOT_DEMOTE_SELF");
                });

        // Đổi vai trò thành công -> thu hồi toàn bộ refresh token & ghi audit
        User staff = User.builder()
                .id(15L)
                .email("rc.upgrade@clinic.local")
                .passwordHash("hash")
                .fullName("Lễ tân A")
                .phone("0912345678")
                .role(Role.RECEPTIONIST)
                .status(UserStatus.ACTIVE)
                .build();
        when(userRepository.findById(15L)).thenReturn(Optional.of(staff));
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminActor));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminUserResponse updated = adminUserService.updateUserRole(
                15L,
                new UpdateUserRoleRequest(Role.DOCTOR),
                1L,
                "127.0.0.1"
        );
        assertThat(updated.role()).isEqualTo(Role.DOCTOR);
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(15L), eq(LocalDateTime.now(fixedClock)));
        verify(systemAuditService).record(eq(adminActor), eq("ADMIN_UPDATE_ROLE"), eq("USER"), eq("15"), eq("127.0.0.1"), anyString());
    }
}
