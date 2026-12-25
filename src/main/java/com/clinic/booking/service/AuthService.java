package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.auth.AuthResponse;
import com.clinic.booking.dto.auth.AuthUserSummary;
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
import com.clinic.booking.security.JwtService;
import com.clinic.booking.security.JwtTokenType;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthService {

    public static final int MAX_FAILED_LOGIN_ATTEMPTS = 5;
    public static final int LOCKOUT_DURATION_MINUTES = 15;
    public static final int FAILED_ATTEMPT_WINDOW_MINUTES = 15;
    public static final int PASSWORD_RESET_EXPIRATION_MINUTES = 15;
    private static final int RESET_TOKEN_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final DateTimeFormatter PATIENT_CODE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
    // Hash BCrypt giả (cost 10) để cân bằng thời gian khi email không tồn tại (chống timing oracle)
    private static final String DUMMY_BCRYPT_HASH =
            "$2a$10$orHQrik41Ln0BBuWq9V0..virY8hgq3n4iiDEZ7bkiPx/nI62Dwcu";

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SystemAuditService systemAuditService;
    private final AuthEmailService authEmailService;
    private final Clock clinicClock;

    @Transactional
    public RegisterResponse register(RegisterRequest request, String clientIp) {
        if (!request.password().equals(request.confirmPassword())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "Mật khẩu xác nhận không khớp."
            );
        }

        String normalizedFullName = normalizeRequiredFullName(request.fullName());
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "Email này đã được sử dụng."
            );
        }

        User user = User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(normalizedFullName)
                .phone(request.phone().trim())
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .failedLoginAttempts(0)
                .build();
        User savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "Email này đã được sử dụng."
            );
        }

        String patientCode = generateUniquePatientCode();
        Patient patient = Patient.builder()
                .user(savedUser)
                .patientCode(patientCode)
                .fullName(savedUser.getFullName())
                .phone(savedUser.getPhone())
                .bloodType("UNKNOWN")
                .build();
        Patient savedPatient = patientRepository.save(patient);

        systemAuditService.record(
                savedUser,
                "REGISTER_PATIENT",
                "USER",
                String.valueOf(savedUser.getId()),
                clientIp,
                "Đăng ký tài khoản bệnh nhân mới với mã hồ sơ " + patientCode
        );

        String targetEmail = savedUser.getEmail();
        String targetName = savedUser.getFullName();
        runAfterCommit(() -> authEmailService.sendWelcomeEmail(targetEmail, targetName, patientCode));

        return new RegisterResponse(
                savedUser.getId(),
                savedPatient.getId(),
                savedPatient.getPatientCode(),
                savedUser.getFullName(),
                savedUser.getEmail(),
                savedUser.getRole(),
                "Đăng ký tài khoản bệnh nhân thành công."
        );
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public AuthResponse login(LoginRequest request, String clientIp) {
        String normalizedEmail = normalizeEmail(request.email());
        LocalDateTime now = LocalDateTime.now(clinicClock);

        User user = findUserForLogin(normalizedEmail).orElse(null);
        if (user == null) {
            // Thực hiện so sánh BCrypt giả để tránh timing oracle phát hiện email tồn tại
            passwordEncoder.matches(request.password(), DUMMY_BCRYPT_HASH);
            systemAuditService.record(
                    null,
                    "LOGIN_FAILED",
                    "USER",
                    null,
                    clientIp,
                    "Đăng nhập thất bại: email không tồn tại"
            );
            throw invalidCredentialsException();
        }

        if (!user.isActive()) {
            systemAuditService.record(
                    user,
                    "LOGIN_BLOCKED_INACTIVE",
                    "USER",
                    String.valueOf(user.getId()),
                    clientIp,
                    "Đăng nhập bị từ chối do tài khoản INACTIVE"
            );
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_INACTIVE",
                    "Tài khoản đã bị khóa, vui lòng liên hệ phòng khám."
            );
        }

        if (user.isLocked(now)) {
            long remainingMinutes = calculateRemainingLockMinutes(now, user.getLockedUntil());
            systemAuditService.record(
                    user,
                    "LOGIN_BLOCKED_LOCKED",
                    "USER",
                    String.valueOf(user.getId()),
                    clientIp,
                    "Đăng nhập bị từ chối do tài khoản đang tạm khóa đến " + user.getLockedUntil()
            );
            throw new BusinessException(
                    HttpStatus.LOCKED,
                    "ACCOUNT_LOCKED",
                    "Tài khoản đang bị tạm khóa do đăng nhập sai nhiều lần. Vui lòng thử lại sau "
                            + remainingMinutes + " phút."
            );
        }

        // Nếu thời gian khóa cũ đã hết hạn, tự động đặt lại bộ đếm
        if (user.getLockedUntil() != null && !user.getLockedUntil().isAfter(now)) {
            user.setLockedUntil(null);
            user.setFailedLoginAttempts(0);
            user.setFirstFailedLoginAt(null);
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            handleFailedLogin(user, now, clientIp);
        }

        user.setFailedLoginAttempts(0);
        user.setFirstFailedLoginAt(null);
        user.setLockedUntil(null);
        user.setLastLoginAt(now);
        userRepository.save(user);

        AuthResponse response = issueSessionTokens(user, now);

        systemAuditService.record(
                user,
                "LOGIN_SUCCESS",
                "USER",
                String.valueOf(user.getId()),
                clientIp,
                "Đăng nhập thành công với vai trò " + user.getRole().name()
        );

        return response;
    }

    @Transactional
    public AuthResponse authenticateOAuth2Patient(
            AuthProvider provider,
            String providerId,
            String rawEmail,
            String rawFullName,
            String clientIp
    ) {
        return authenticateOAuth2Patient(provider, providerId, rawEmail, rawFullName, true, clientIp);
    }

    @Transactional
    public AuthResponse authenticateOAuth2Patient(
            AuthProvider provider,
            String providerId,
            String rawEmail,
            String rawFullName,
            boolean emailVerified,
            String clientIp
    ) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "OAUTH2_EMAIL_MISSING",
                    "Tài khoản " + provider.name() + " không cung cấp địa chỉ email hợp lệ. Vui lòng cấp quyền email hoặc đăng ký thủ công."
            );
        }

        String normalizedEmail = normalizeEmail(rawEmail);
        String trimmedProviderId = providerId != null ? providerId.trim() : null;
        String resolvedFullName;
        if (rawFullName == null || rawFullName.isBlank()) {
            int atIndex = normalizedEmail.indexOf('@');
            resolvedFullName = atIndex > 0 ? normalizedEmail.substring(0, atIndex) : normalizedEmail;
        } else {
            resolvedFullName = rawFullName.trim();
        }
        if (resolvedFullName.length() > 100) {
            resolvedFullName = resolvedFullName.substring(0, 100);
        }
        if (resolvedFullName.length() < 2) {
            resolvedFullName = "Bệnh nhân";
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);

        // Ưu tiên tra cứu theo cặp (authProvider, providerId) để tránh mất tài khoản khi đổi email hoặc bị chiếm tài khoản qua provider khác
        User user = null;
        if (trimmedProviderId != null && !trimmedProviderId.isBlank()) {
            user = userRepository.findByAuthProviderAndProviderId(provider, trimmedProviderId).orElse(null);
        }
        if (user == null) {
            user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        }

        if (user == null) {
            User newUser = User.builder()
                    .email(normalizedEmail)
                    .passwordHash(passwordEncoder.encode(generateSecureResetToken()))
                    .fullName(resolvedFullName)
                    .phone("")
                    .role(Role.PATIENT)
                    .status(UserStatus.ACTIVE)
                    .authProvider(provider)
                    .providerId(trimmedProviderId)
                    .failedLoginAttempts(0)
                    .lastLoginAt(now)
                    .build();
            user = userRepository.save(newUser);

            String patientCode = generateUniquePatientCode();
            Patient patient = Patient.builder()
                    .user(user)
                    .patientCode(patientCode)
                    .fullName(user.getFullName())
                    .phone("")
                    .bloodType("UNKNOWN")
                    .build();
            patientRepository.save(patient);

            systemAuditService.record(
                    user,
                    "OAUTH2_REGISTER_PATIENT",
                    "USER",
                    String.valueOf(user.getId()),
                    clientIp,
                    "Đăng ký bệnh nhân qua " + provider.name() + " với mã hồ sơ " + patientCode
            );

            String targetEmail = user.getEmail();
            String targetName = user.getFullName();
            runAfterCommit(() -> authEmailService.sendWelcomeEmail(targetEmail, targetName, patientCode));
        } else {
            if (user.getRole() != Role.PATIENT) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "OAUTH2_PATIENT_ONLY",
                        "Đăng nhập bằng Google/Facebook chỉ dành cho tài khoản Bệnh nhân. Nhân sự vui lòng đăng nhập bằng Email & Mật khẩu."
                );
            }
            if (!user.isActive()) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "ACCOUNT_INACTIVE",
                        "Tài khoản đã bị khóa, vui lòng liên hệ phòng khám."
                );
            }
            if (user.isLocked(now)) {
                long remainingMinutes = calculateRemainingLockMinutes(now, user.getLockedUntil());
                throw new BusinessException(
                        HttpStatus.LOCKED,
                        "ACCOUNT_LOCKED",
                        "Tài khoản đang bị tạm khóa. Vui lòng thử lại sau " + remainingMinutes + " phút."
                );
            }

            AuthProvider existingProvider = user.getAuthProvider() != null ? user.getAuthProvider() : AuthProvider.LOCAL;
            String existingProviderId = user.getProviderId();

            if (existingProvider == AuthProvider.LOCAL) {
                // Chỉ cho phép liên kết tự động với tài khoản LOCAL khi email đã được nhà cung cấp xác minh
                if (!emailVerified) {
                    throw new BusinessException(
                            HttpStatus.FORBIDDEN,
                            "OAUTH2_EMAIL_NOT_VERIFIED",
                            "Email từ " + provider.name() + " chưa được xác minh nên không thể tự động liên kết với tài khoản sẵn có. Vui lòng đăng nhập bằng mật khẩu."
                    );
                }
                user.setAuthProvider(provider);
                if (trimmedProviderId != null && !trimmedProviderId.isBlank()) {
                    user.setProviderId(trimmedProviderId);
                }
            } else {
                boolean providerDiffers = existingProvider != provider;
                boolean providerIdDiffers = existingProviderId != null
                        && !existingProviderId.isBlank()
                        && trimmedProviderId != null
                        && !trimmedProviderId.isBlank()
                        && !existingProviderId.equals(trimmedProviderId);
                if (providerDiffers || providerIdDiffers) {
                    throw new BusinessException(
                            HttpStatus.FORBIDDEN,
                            "OAUTH2_PROVIDER_MISMATCH",
                            "Email này đã được liên kết với phương thức đăng nhập " + existingProvider.name()
                                    + ". Vui lòng đăng nhập đúng phương thức đã đăng ký."
                    );
                }
                if ((existingProviderId == null || existingProviderId.isBlank())
                        && trimmedProviderId != null && !trimmedProviderId.isBlank()) {
                    user.setProviderId(trimmedProviderId);
                }
            }

            user.setFailedLoginAttempts(0);
            user.setFirstFailedLoginAt(null);
            user.setLockedUntil(null);
            user.setLastLoginAt(now);
            user = userRepository.save(user);

            systemAuditService.record(
                    user,
                    "OAUTH2_LOGIN_SUCCESS",
                    "USER",
                    String.valueOf(user.getId()),
                    clientIp,
                    "Đăng nhập thành công qua " + provider.name()
            );
        }

        return issueSessionTokens(user, now);
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public AuthResponse refreshToken(String rawRefreshToken, String clientIp) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw invalidRefreshTokenException();
        }

        Claims claims;
        try {
            claims = jwtService.parseClaims(rawRefreshToken);
        } catch (JwtException | IllegalArgumentException ex) {
            throw invalidRefreshTokenException();
        }

        String tokenType = claims.get(JwtService.CLAIM_TOKEN_TYPE, String.class);
        if (!JwtTokenType.REFRESH.name().equals(tokenType)) {
            throw invalidRefreshTokenException();
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        String tokenHash = sha256Hex(rawRefreshToken);

        RefreshToken storedToken = findRefreshTokenForRotation(tokenHash)
                .orElseThrow(this::invalidRefreshTokenException);

        User user = storedToken.getUser();
        if (!user.isActive()) {
            if (!storedToken.isRevoked()) {
                storedToken.revoke(now);
                refreshTokenRepository.save(storedToken);
            }
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_INACTIVE",
                    "Tài khoản đã bị khóa, vui lòng liên hệ phòng khám."
            );
        }

        if (storedToken.isRevoked()) {
            // Phát hiện tái sử dụng Refresh Token đã thu hồi -> thu hồi toàn bộ phiên của tài khoản
            refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);
            user.setTokensValidAfter(nextTokensValidAfter(now));
            userRepository.save(user);
            systemAuditService.record(
                    user,
                    "TOKEN_REUSE_DETECTED",
                    "REFRESH_TOKEN",
                    storedToken.getTokenId(),
                    clientIp,
                    "Phát hiện tái sử dụng Refresh Token đã thu hồi; đã vô hiệu hóa toàn bộ phiên đăng nhập."
            );
            throw invalidRefreshTokenException();
        }

        if (storedToken.isExpired(now)) {
            throw invalidRefreshTokenException();
        }

        if (user.isLocked(now)) {
            storedToken.revoke(now);
            refreshTokenRepository.save(storedToken);
            throw invalidRefreshTokenException();
        }

        // Thu hồi refresh token cũ và cấp cặp token mới (token rotation)
        storedToken.revoke(now);
        refreshTokenRepository.save(storedToken);

        AuthResponse response = issueSessionTokens(user, now);

        systemAuditService.record(
                user,
                "TOKEN_REFRESH",
                "REFRESH_TOKEN",
                storedToken.getTokenId(),
                clientIp,
                "Làm mới Access Token thành công"
        );

        return response;
    }

    @Transactional
    public void logout(String rawRefreshToken, Long authenticatedUserId, String clientIp) {
        LocalDateTime now = LocalDateTime.now(clinicClock);
        User actor = null;
        String targetId = null;
        boolean matchedActiveToken = false;

        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String tokenHash = sha256Hex(rawRefreshToken);
            RefreshToken storedToken = refreshTokenRepository.findByTokenHash(tokenHash).orElse(null);
            if (storedToken != null) {
                if (!storedToken.isRevoked()) {
                    storedToken.revoke(now);
                    refreshTokenRepository.save(storedToken);
                    matchedActiveToken = true;
                }
                actor = storedToken.getUser();
                targetId = storedToken.getTokenId();
            }
        }

        // Nếu người dùng đã xác thực nhưng gửi kèm token cũ/không khớp hoặc không gửi refreshToken -> vẫn thu hồi toàn bộ phiên
        if (authenticatedUserId != null && !matchedActiveToken) {
            refreshTokenRepository.revokeAllActiveByUserId(authenticatedUserId, now);
            if (actor == null) {
                actor = userRepository.findById(authenticatedUserId).orElse(null);
            }
            if (targetId == null) {
                targetId = String.valueOf(authenticatedUserId);
            }
        }

        if (actor == null && authenticatedUserId != null) {
            actor = userRepository.findById(authenticatedUserId).orElse(null);
        }

        if (actor != null) {
            actor.setTokensValidAfter(nextTokensValidAfter(now));
            userRepository.save(actor);
        }

        // Tránh spam system_audit_logs với các request logout ẩn danh không kèm token hợp lệ
        if (actor != null || targetId != null) {
            systemAuditService.record(
                    actor,
                    "LOGOUT",
                    "REFRESH_TOKEN",
                    targetId,
                    clientIp,
                    "Đăng xuất và thu hồi phiên đăng nhập"
            );
        }
    }

    @Transactional
    public MessageResponse changePassword(Long authenticatedUserId, ChangePasswordRequest request, String clientIp) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "Mật khẩu xác nhận không khớp."
            );
        }

        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.UNAUTHORIZED,
                        "UNAUTHORIZED",
                        "Tài khoản không tồn tại hoặc phiên đăng nhập không hợp lệ."
                ));

        if (!user.isActive()) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_INACTIVE",
                    "Tài khoản đã bị khóa, vui lòng liên hệ phòng khám."
            );
        }

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENT_PASSWORD",
                    "Mật khẩu hiện tại không chính xác."
            );
        }

        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SAME_AS_CURRENT_PASSWORD",
                    "Mật khẩu mới phải khác mật khẩu hiện tại."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setTokensValidAfter(nextTokensValidAfter(now));
        userRepository.save(user);

        refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);
        passwordResetTokenRepository.invalidateAllUnusedByUserId(user.getId(), now);

        systemAuditService.record(
                user,
                "CHANGE_PASSWORD",
                "USER",
                String.valueOf(user.getId()),
                clientIp,
                "Đổi mật khẩu thành công và thu hồi toàn bộ phiên đăng nhập cũ"
        );

        return new MessageResponse("Đổi mật khẩu thành công. Vui lòng đăng nhập lại trên các thiết bị khác.");
    }

    @Transactional
    public MessageResponse forgotPassword(ForgotPasswordRequest request, String clientIp) {
        String normalizedEmail = normalizeEmail(request.email());
        LocalDateTime now = LocalDateTime.now(clinicClock);

        userRepository.findByEmailIgnoreCase(normalizedEmail)
                .filter(User::isActive)
                .ifPresent(user -> {
                    passwordResetTokenRepository.invalidateAllUnusedByUserId(user.getId(), now);

                    String rawToken = generateSecureResetToken();
                    PasswordResetToken resetToken = PasswordResetToken.builder()
                            .user(user)
                            .tokenHash(sha256Hex(rawToken))
                            .expiresAt(now.plusMinutes(PASSWORD_RESET_EXPIRATION_MINUTES))
                            .used(false)
                            .createdAt(now)
                            .build();
                    passwordResetTokenRepository.save(resetToken);

                    String targetEmail = user.getEmail();
                    String targetName = user.getFullName();
                    runAfterCommit(() -> authEmailService.sendPasswordResetEmail(targetEmail, targetName, rawToken));

                    systemAuditService.record(
                            user,
                            "FORGOT_PASSWORD_REQUESTED",
                            "USER",
                            String.valueOf(user.getId()),
                            clientIp,
                            "Tạo token khôi phục mật khẩu (hiệu lực 15 phút)"
                    );
                });

        // Luôn trả thông báo chung để không lộ email có tồn tại hay không (FR-AUTH-05)
        return new MessageResponse("Nếu email tồn tại trong hệ thống, liên kết khôi phục đã được gửi.");
    }

    @Transactional
    public MessageResponse resetPassword(ResetPasswordRequest request, String clientIp) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "Mật khẩu xác nhận không khớp."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        String tokenHash = sha256Hex(request.token().trim());

        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(this::invalidOrExpiredResetTokenException);

        if (resetToken.isUsed() || resetToken.isExpired(now)) {
            throw invalidOrExpiredResetTokenException();
        }

        User user = resetToken.getUser();
        if (!user.isActive()) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_INACTIVE",
                    "Tài khoản đã bị khóa, vui lòng liên hệ phòng khám."
            );
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setFailedLoginAttempts(0);
        user.setFirstFailedLoginAt(null);
        user.setLockedUntil(null);
        user.setTokensValidAfter(nextTokensValidAfter(now));
        userRepository.save(user);

        resetToken.markUsed(now);
        passwordResetTokenRepository.save(resetToken);
        passwordResetTokenRepository.invalidateAllUnusedByUserId(user.getId(), now);
        refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);

        systemAuditService.record(
                user,
                "RESET_PASSWORD_SUCCESS",
                "USER",
                String.valueOf(user.getId()),
                clientIp,
                "Đặt lại mật khẩu bằng token khôi phục thành công và thu hồi phiên cũ"
        );

        return new MessageResponse("Đặt lại mật khẩu thành công. Bạn có thể đăng nhập bằng mật khẩu mới.");
    }

    private Optional<User> findUserForLogin(String normalizedEmail) {
        Optional<User> locked = userRepository.findByEmailIgnoreCaseForUpdate(normalizedEmail);
        if (locked != null && locked.isPresent()) {
            return locked;
        }
        return userRepository.findByEmailIgnoreCase(normalizedEmail);
    }

    private Optional<RefreshToken> findRefreshTokenForRotation(String tokenHash) {
        Optional<RefreshToken> locked = refreshTokenRepository.findByTokenHashForUpdate(tokenHash);
        if (locked != null && locked.isPresent()) {
            return locked;
        }
        return refreshTokenRepository.findByTokenHash(tokenHash);
    }

    private void handleFailedLogin(User user, LocalDateTime now, String clientIp) {
        LocalDateTime windowStart = user.getFirstFailedLoginAt();
        if (windowStart == null || !windowStart.plusMinutes(FAILED_ATTEMPT_WINDOW_MINUTES).isAfter(now)) {
            user.setFirstFailedLoginAt(now);
            user.setFailedLoginAttempts(1);
        } else {
            int currentAttempts = user.getFailedLoginAttempts() == null ? 0 : user.getFailedLoginAttempts();
            user.setFailedLoginAttempts(currentAttempts + 1);
        }

        if (user.getFailedLoginAttempts() >= MAX_FAILED_LOGIN_ATTEMPTS) {
            user.setLockedUntil(now.plusMinutes(LOCKOUT_DURATION_MINUTES));
            userRepository.save(user);

            systemAuditService.record(
                    user,
                    "ACCOUNT_LOCKED",
                    "USER",
                    String.valueOf(user.getId()),
                    clientIp,
                    "Tài khoản bị tạm khóa 15 phút sau 5 lần nhập sai mật khẩu liên tiếp"
            );

            throw new BusinessException(
                    HttpStatus.LOCKED,
                    "ACCOUNT_LOCKED",
                    "Bạn đã nhập sai mật khẩu 5 lần liên tiếp trong 15 phút. Tài khoản bị tạm khóa trong 15 phút."
            );
        }

        userRepository.save(user);

        systemAuditService.record(
                user,
                "LOGIN_FAILED",
                "USER",
                String.valueOf(user.getId()),
                clientIp,
                "Sai mật khẩu lần thứ " + user.getFailedLoginAttempts()
        );

        throw invalidCredentialsException();
    }

    private AuthResponse issueSessionTokens(User user, LocalDateTime now) {
        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = jwtService.generateRefreshToken(user);
        String tokenId = jwtService.extractTokenId(refreshToken);
        Instant expiresInstant = jwtService.extractExpiration(refreshToken);
        LocalDateTime expiresAt = LocalDateTime.ofInstant(expiresInstant, TimeConfig.CLINIC_ZONE);

        RefreshToken entity = RefreshToken.builder()
                .user(user)
                .tokenId(tokenId)
                .tokenHash(sha256Hex(refreshToken))
                .expiresAt(expiresAt)
                .revoked(false)
                .createdAt(now)
                .build();
        refreshTokenRepository.save(entity);

        return new AuthResponse(
                accessToken,
                refreshToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                new AuthUserSummary(
                        user.getId(),
                        user.getFullName(),
                        user.getEmail(),
                        user.getRole()
                )
        );
    }

    private String generateUniquePatientCode() {
        String datePart = LocalDate.now(clinicClock).format(PATIENT_CODE_DATE_FORMAT);
        String prefix = "PAT-" + datePart + "-";
        Long seqValue = patientRepository.nextPatientCodeSequence();
        long sequence = (seqValue != null && seqValue > 0)
                ? seqValue
                : patientRepository.countByPatientCodeStartingWith(prefix) + 1;
        String code = prefix + String.format("%04d", sequence);
        while (patientRepository.existsByPatientCode(code)) {
            sequence++;
            code = prefix + String.format("%04d", sequence);
        }
        return code;
    }

    private String normalizeRequiredFullName(String fullName) {
        String trimmed = fullName == null ? "" : fullName.trim();
        if (trimmed.length() < 2 || trimmed.length() > 100) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Họ tên phải có độ dài từ 2 đến 100 ký tự."
            );
        }
        return trimmed;
    }

    private LocalDateTime nextTokensValidAfter(LocalDateTime now) {
        // Cộng 1ms trên mốc cắt mili-giây để Access Token cấp cùng mili-giây trước khi logout/đổi MK bị từ chối ngay lập tức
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

    private long calculateRemainingLockMinutes(LocalDateTime now, LocalDateTime lockedUntil) {
        long seconds = Math.max(1L, Duration.between(now, lockedUntil).getSeconds());
        return (seconds + 59L) / 60L;
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private BusinessException invalidCredentialsException() {
        return new BusinessException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_CREDENTIALS",
                "Email hoặc mật khẩu không chính xác."
        );
    }

    private BusinessException invalidRefreshTokenException() {
        return new BusinessException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_REFRESH_TOKEN",
                "Phiên đăng nhập đã hết hạn hoặc không hợp lệ. Vui lòng đăng nhập lại."
        );
    }

    private BusinessException invalidOrExpiredResetTokenException() {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "INVALID_OR_EXPIRED_RESET_TOKEN",
                "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn. Vui lòng gửi lại yêu cầu mới."
        );
    }

    private String generateSecureResetToken() {
        byte[] bytes = new byte[RESET_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is not available", ex);
        }
    }
}
