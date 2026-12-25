package com.clinic.booking.service;

import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.admin.AdminUserResponse;
import com.clinic.booking.dto.admin.CreateStaffUserRequest;
import com.clinic.booking.dto.admin.UpdateUserRoleRequest;
import com.clinic.booking.dto.admin.UpdateUserStatusRequest;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.RefreshTokenRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.util.SqlLikeUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class AdminUserService {

    private static final int MAX_KEYWORD_LENGTH = 100;
    private static final Pattern STRONG_PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).{8,64}$");
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SPECIAL = "@#$%!&*";
    private static final String ALL_CHARS = UPPER + LOWER + DIGITS + SPECIAL;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final DoctorRepository doctorRepository;
    private final PasswordEncoder passwordEncoder;
    private final SystemAuditService systemAuditService;
    private final AuthEmailService authEmailService;
    private final Clock clinicClock;

    public AdminUserService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            SystemAuditService systemAuditService,
            AuthEmailService authEmailService,
            Clock clinicClock
    ) {
        this(userRepository, refreshTokenRepository, null, passwordEncoder, systemAuditService, authEmailService, clinicClock);
    }

    @Autowired
    public AdminUserService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            DoctorRepository doctorRepository,
            PasswordEncoder passwordEncoder,
            SystemAuditService systemAuditService,
            AuthEmailService authEmailService,
            Clock clinicClock
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.doctorRepository = doctorRepository;
        this.passwordEncoder = passwordEncoder;
        this.systemAuditService = systemAuditService;
        this.authEmailService = authEmailService;
        this.clinicClock = clinicClock;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> listUsers(
            Role role,
            UserStatus status,
            String keyword,
            Pageable pageable
    ) {
        String normalizedKeyword = normalizeKeywordPattern(keyword);
        Page<AdminUserResponse> page = userRepository
                .searchUsers(role, status, normalizedKeyword, pageable)
                .map(AdminUserResponse::from);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public AdminUserResponse getUserById(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản với ID: " + userId));
        return AdminUserResponse.from(user);
    }

    @Transactional
    public AdminUserResponse createStaffUser(CreateStaffUserRequest request, Long adminUserId, String clientIp) {
        if (request.role() == Role.PATIENT) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_STAFF_ROLE",
                    "Chỉ được tạo tài khoản nhân sự với vai trò DOCTOR, RECEPTIONIST hoặc ADMIN."
            );
        }

        String normalizedFullName = request.fullName().trim();
        if (normalizedFullName.length() < 2 || normalizedFullName.length() > 100) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Họ tên phải có độ dài từ 2 đến 100 ký tự."
            );
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "Email này đã được sử dụng."
            );
        }

        String rawPassword;
        boolean autoGeneratedPassword = false;
        if (request.password() != null && !request.password().isBlank()) {
            if (!STRONG_PASSWORD_PATTERN.matcher(request.password()).matches()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "WEAK_PASSWORD",
                        "Mật khẩu phải dài 8-64 ký tự, gồm chữ hoa, chữ thường, chữ số và ký tự đặc biệt."
                );
            }
            rawPassword = request.password();
        } else {
            rawPassword = generateTemporaryPassword();
            autoGeneratedPassword = true;
        }

        User staffUser = User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .fullName(normalizedFullName)
                .phone(request.phone().trim())
                .role(request.role())
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(0)
                .build();
        User saved;
        try {
            saved = userRepository.saveAndFlush(staffUser);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "Email này đã được sử dụng."
            );
        }

        User adminActor = userRepository.findById(adminUserId).orElse(null);
        systemAuditService.record(
                adminActor,
                "ADMIN_CREATE_USER",
                "USER",
                String.valueOf(saved.getId()),
                clientIp,
                "Admin tạo tài khoản nhân sự " + saved.getEmail() + " với vai trò " + saved.getRole().name()
        );

        String targetEmail = saved.getEmail();
        String targetFullName = saved.getFullName();
        Role targetRole = saved.getRole();
        String emailPassword = autoGeneratedPassword ? rawPassword : null;
        runAfterCommit(() -> authEmailService.sendStaffAccountCreatedEmail(
                targetEmail,
                targetFullName,
                targetRole,
                emailPassword
        ));

        return AdminUserResponse.from(saved);
    }

    @Transactional
    public AdminUserResponse updateUserStatus(
            Long targetUserId,
            UpdateUserStatusRequest request,
            Long adminUserId,
            String clientIp
    ) {
        if (targetUserId.equals(adminUserId) && request.status() == UserStatus.INACTIVE) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CANNOT_LOCK_SELF",
                    "Không thể tự khóa tài khoản quản trị đang sử dụng."
            );
        }

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản với ID: " + targetUserId));

        LocalDateTime now = LocalDateTime.now(clinicClock);
        target.setStatus(request.status());
        if (request.status() == UserStatus.INACTIVE) {
            target.setTokensValidAfter(nextTokensValidAfter(now));
            refreshTokenRepository.revokeAllActiveByUserId(target.getId(), now);
        } else {
            // Khi mở khóa, xóa cả trạng thái tạm khóa do đăng nhập sai nếu có
            target.setLockedUntil(null);
            target.setFailedLoginAttempts(0);
            target.setFirstFailedLoginAt(null);
        }

        User saved = userRepository.saveAndFlush(target);
        User adminActor = userRepository.findById(adminUserId).orElse(null);
        String action = request.status() == UserStatus.INACTIVE ? "ADMIN_LOCK_USER" : "ADMIN_UNLOCK_USER";

        systemAuditService.record(
                adminActor,
                action,
                "USER",
                String.valueOf(saved.getId()),
                clientIp,
                "Cập nhật trạng thái tài khoản " + saved.getEmail() + " thành " + saved.getStatus().name()
        );

        return AdminUserResponse.from(saved);
    }

    @Transactional
    public AdminUserResponse updateUserRole(
            Long targetUserId,
            UpdateUserRoleRequest request,
            Long adminUserId,
            String clientIp
    ) {
        if (request.role() == Role.PATIENT) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_STAFF_ROLE",
                    "Không thể gán vai trò PATIENT thông qua chức năng quản lý nhân sự."
            );
        }

        if (targetUserId.equals(adminUserId) && request.role() != Role.ADMIN) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CANNOT_DEMOTE_SELF",
                    "Không thể tự hạ quyền tài khoản quản trị đang sử dụng."
            );
        }

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản với ID: " + targetUserId));

        if (target.getRole() == Role.PATIENT) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CANNOT_CHANGE_PATIENT_ROLE",
                    "Không thể chuyển đổi tài khoản Bệnh nhân (PATIENT) sang vai trò nhân sự."
            );
        }

        if (target.getRole() == Role.DOCTOR && request.role() != Role.DOCTOR && doctorRepository != null) {
            Optional<Doctor> doctorOpt = doctorRepository.findByUserId(target.getId());
            if (doctorOpt.isPresent() && doctorOpt.get().getStatus() == DoctorStatus.ACTIVE) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "DOCTOR_PROFILE_ACTIVE",
                        "Không thể đổi vai trò của bác sĩ đang có hồ sơ chuyên môn ACTIVE. Vui lòng ngừng hoạt động hồ sơ bác sĩ trước."
                );
            }
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        Role oldRole = target.getRole();
        target.setRole(request.role());
        target.setTokensValidAfter(nextTokensValidAfter(now));
        User saved = userRepository.saveAndFlush(target);

        refreshTokenRepository.revokeAllActiveByUserId(saved.getId(), now);

        User adminActor = userRepository.findById(adminUserId).orElse(null);
        systemAuditService.record(
                adminActor,
                "ADMIN_UPDATE_ROLE",
                "USER",
                String.valueOf(saved.getId()),
                clientIp,
                "Đổi vai trò tài khoản " + saved.getEmail() + " từ " + oldRole + " sang " + saved.getRole()
        );

        return AdminUserResponse.from(saved);
    }

    private String normalizeKeywordPattern(String keyword) {
        if (keyword == null) {
            return null;
        }
        String trimmed = keyword.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_KEYWORD_LENGTH) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_KEYWORD",
                    "Từ khóa tìm kiếm không được vượt quá 100 ký tự."
            );
        }
        return SqlLikeUtils.toContainsPattern(trimmed);
    }

    private LocalDateTime nextTokensValidAfter(LocalDateTime now) {
        return now.truncatedTo(ChronoUnit.MILLIS).plusNanos(1_000_000L);
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private String generateTemporaryPassword() {
        char[] chars = new char[12];
        chars[0] = UPPER.charAt(SECURE_RANDOM.nextInt(UPPER.length()));
        chars[1] = LOWER.charAt(SECURE_RANDOM.nextInt(LOWER.length()));
        chars[2] = DIGITS.charAt(SECURE_RANDOM.nextInt(DIGITS.length()));
        chars[3] = SPECIAL.charAt(SECURE_RANDOM.nextInt(SPECIAL.length()));
        for (int i = 4; i < chars.length; i++) {
            chars[i] = ALL_CHARS.charAt(SECURE_RANDOM.nextInt(ALL_CHARS.length()));
        }
        // Fisher-Yates shuffle
        for (int i = chars.length - 1; i > 0; i--) {
            int j = SECURE_RANDOM.nextInt(i + 1);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }
        return new String(chars);
    }
}
