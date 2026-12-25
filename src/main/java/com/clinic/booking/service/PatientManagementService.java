package com.clinic.booking.service;

import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.patient.CreateWalkInPatientRequest;
import com.clinic.booking.dto.patient.PatientSummaryResponse;
import com.clinic.booking.dto.patient.UpdateAdminPatientRequest;
import com.clinic.booking.entity.AuthProvider;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.RefreshTokenRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.util.SqlLikeUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PatientManagementService {

    private static final int MAX_KEYWORD_LENGTH = 100;
    private static final int MIN_BIRTH_YEAR = 1900;
    private static final int MAX_PATIENT_AGE = 130;
    private static final String DEFAULT_BLOOD_TYPE = "UNKNOWN";
    private static final DateTimeFormatter PATIENT_CODE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String TEMP_PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!@#$%^&*";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final PatientRepository patientRepository;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final SystemAuditService systemAuditService;
    private final Clock clinicClock;

    @Transactional(readOnly = true)
    public PageResponse<PatientSummaryResponse> searchPatients(String keyword, int page, int size) {
        String normalizedKeyword = normalizeSearchKeyword(keyword);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(
                safePage,
                safeSize,
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"))
        );

        Page<PatientSummaryResponse> result = patientRepository
                .searchPatients(normalizedKeyword, pageable)
                .map(PatientSummaryResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public PatientSummaryResponse getPatientById(Long patientId) {
        Patient patient = findPatientOrThrow(patientId);
        return PatientSummaryResponse.from(patient);
    }

    @Transactional
    public PatientSummaryResponse createWalkInPatient(
            CreateWalkInPatientRequest request,
            Long actorUserId,
            String clientIp
    ) {
        validateDateOfBirth(request.dateOfBirth());

        String normalizedFullName = normalizeRequiredFullName(request.fullName());
        String normalizedPhone = request.phone().trim();
        String normalizedEmail = normalizeEmail(request.email());

        User linkedUser = null;
        if (normalizedEmail != null) {
            Optional<User> existingUserOpt = userRepository.findByEmailIgnoreCase(normalizedEmail);
            if (existingUserOpt.isPresent()) {
                User existingUser = existingUserOpt.get();
                Optional<Patient> existingPatient = patientRepository.findByUserId(existingUser.getId());
                String detail = existingPatient
                        .map(p -> " (mã hồ sơ: " + p.getPatientCode() + ")")
                        .orElse("");
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "EMAIL_ALREADY_EXISTS",
                        "Email đã tồn tại trong hệ thống" + detail + ". Vui lòng mở hồ sơ bệnh nhân hiện có."
                );
            }

            User newUser = User.builder()
                    .email(normalizedEmail)
                    .passwordHash(passwordEncoder.encode(generateRandomPassword()))
                    .fullName(normalizedFullName)
                    .phone(normalizedPhone)
                    .role(Role.PATIENT)
                    .status(UserStatus.ACTIVE)
                    .authProvider(AuthProvider.LOCAL)
                    .failedLoginAttempts(0)
                    .build();
            try {
                linkedUser = userRepository.saveAndFlush(newUser);
            } catch (DataIntegrityViolationException ex) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "EMAIL_ALREADY_EXISTS",
                        "Email đã tồn tại trong hệ thống. Vui lòng mở hồ sơ bệnh nhân hiện có."
                );
            }
        }

        String patientCode = generateUniquePatientCode();
        Patient patient = Patient.builder()
                .user(linkedUser)
                .patientCode(patientCode)
                .fullName(normalizedFullName)
                .phone(normalizedPhone)
                .dateOfBirth(request.dateOfBirth())
                .gender(request.gender())
                .address(trimToNull(request.address()))
                .bloodType(DEFAULT_BLOOD_TYPE)
                .emergencyContactName(trimToNull(request.emergencyContactName()))
                .emergencyContactPhone(trimToNull(request.emergencyContactPhone()))
                .build();

        Patient savedPatient = patientRepository.saveAndFlush(patient);

        User actor = actorUserId != null ? userRepository.findById(actorUserId).orElse(null) : null;
        systemAuditService.record(
                actor,
                "CREATE_WALK_IN_PATIENT",
                "PATIENTS",
                String.valueOf(savedPatient.getId()),
                clientIp,
                "Tạo hồ sơ bệnh nhân walk-in mới với mã " + savedPatient.getPatientCode()
                        + (linkedUser == null ? " (chưa có tài khoản web)" : " (email: " + linkedUser.getEmail() + ")")
        );

        return PatientSummaryResponse.from(savedPatient);
    }

    @Transactional
    public PatientSummaryResponse updatePatientAdminInfo(
            Long patientId,
            UpdateAdminPatientRequest request,
            Long actorUserId,
            String clientIp
    ) {
        Patient patient = findPatientOrThrow(patientId);
        if (request.dateOfBirth() != null) {
            validateDateOfBirth(request.dateOfBirth());
            patient.setDateOfBirth(request.dateOfBirth());
        }
        if (request.gender() != null) {
            patient.setGender(request.gender());
        }

        String normalizedFullName = normalizeRequiredFullName(request.fullName());
        String normalizedPhone = request.phone().trim();
        patient.setFullName(normalizedFullName);
        patient.setPhone(normalizedPhone);
        if (request.address() != null) {
            patient.setAddress(trimToNull(request.address()));
        }
        if (request.emergencyContactName() != null) {
            patient.setEmergencyContactName(trimToNull(request.emergencyContactName()));
        }
        if (request.emergencyContactPhone() != null) {
            patient.setEmergencyContactPhone(trimToNull(request.emergencyContactPhone()));
        }

        User linkedUser = patient.getUser();
        if (linkedUser != null) {
            linkedUser.setFullName(normalizedFullName);
            linkedUser.setPhone(normalizedPhone);
            userRepository.save(linkedUser);
        }

        Patient savedPatient = patientRepository.saveAndFlush(patient);
        User actor = actorUserId != null ? userRepository.findById(actorUserId).orElse(null) : null;
        systemAuditService.record(
                actor,
                "UPDATE_PATIENT_ADMIN_INFO",
                "PATIENTS",
                String.valueOf(savedPatient.getId()),
                clientIp,
                "Cập nhật thông tin hành chính bệnh nhân (" + savedPatient.getPatientCode() + ")."
        );

        return PatientSummaryResponse.from(savedPatient);
    }

    @Transactional
    public PatientSummaryResponse deactivatePatientAccount(
            Long patientId,
            Long actorUserId,
            String clientIp
    ) {
        Patient patient = findPatientOrThrow(patientId);
        User linkedUser = patient.getUser();
        if (linkedUser == null) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "WALK_IN_NO_USER_ACCOUNT",
                    "Hồ sơ bệnh nhân walk-in không có tài khoản đăng nhập để vô hiệu hóa."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        linkedUser.setStatus(UserStatus.INACTIVE);
        refreshTokenRepository.revokeAllActiveByUserId(linkedUser.getId(), now);
        userRepository.save(linkedUser);

        User actor = actorUserId != null ? userRepository.findById(actorUserId).orElse(null) : null;
        systemAuditService.record(
                actor,
                "DEACTIVATE_PATIENT_ACCOUNT",
                "PATIENTS",
                String.valueOf(patient.getId()),
                clientIp,
                "Admin vô hiệu hóa tài khoản bệnh nhân (" + patient.getPatientCode() + ", " + linkedUser.getEmail() + ") theo BR-05."
        );

        return PatientSummaryResponse.from(patient);
    }

    @Transactional
    public void deletePatient(Long patientId, Long actorUserId, String clientIp) {
        Patient patient = findPatientOrThrow(patientId);

        long appointmentCount = patientRepository.countAppointmentsByPatientId(patientId);
        long medicalRecordCount = patientRepository.countMedicalRecordsByPatientId(patientId);
        if (appointmentCount > 0 || medicalRecordCount > 0) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "PATIENT_HAS_CLINICAL_HISTORY",
                    "Không thể xóa cứng bệnh nhân đã phát sinh lịch khám hoặc hồ sơ bệnh án (BR-05). Vui lòng vô hiệu hóa tài khoản thay thế."
            );
        }

        String patientCode = patient.getPatientCode();
        User linkedUser = patient.getUser();
        if (linkedUser != null) {
            LocalDateTime now = LocalDateTime.now(clinicClock);
            linkedUser.setStatus(UserStatus.INACTIVE);
            refreshTokenRepository.revokeAllActiveByUserId(linkedUser.getId(), now);
            userRepository.save(linkedUser);
        }

        patientRepository.delete(patient);

        User actor = actorUserId != null ? userRepository.findById(actorUserId).orElse(null) : null;
        systemAuditService.record(
                actor,
                "DELETE_PATIENT_PROFILE",
                "PATIENTS",
                String.valueOf(patientId),
                clientIp,
                "Admin xóa hồ sơ bệnh nhân chưa phát sinh lịch khám/bệnh án (" + patientCode + ")."
        );
    }

    private Patient findPatientOrThrow(Long patientId) {
        return patientRepository.findWithUserById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ bệnh nhân với ID: " + patientId));
    }

    private String normalizeSearchKeyword(String keyword) {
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
                    "Từ khóa tìm kiếm tối đa 100 ký tự."
            );
        }
        return SqlLikeUtils.toContainsPattern(trimmed);
    }

    private String normalizeRequiredFullName(String fullName) {
        String trimmed = fullName == null ? "" : fullName.trim();
        if (trimmed.length() < 2 || trimmed.length() > 100) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Họ và tên phải từ 2 đến 100 ký tự."
            );
        }
        return trimmed;
    }

    private void validateDateOfBirth(LocalDate dateOfBirth) {
        if (dateOfBirth == null) {
            return;
        }
        LocalDate today = LocalDate.now(clinicClock);
        if (!dateOfBirth.isBefore(today)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_OF_BIRTH",
                    "Ngày sinh phải nhỏ hơn ngày hiện tại."
            );
        }
        int age = Period.between(dateOfBirth, today).getYears();
        if (dateOfBirth.getYear() < MIN_BIRTH_YEAR || age > MAX_PATIENT_AGE) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_OF_BIRTH",
                    "Ngày sinh không hợp lệ (năm sinh từ 1900 và tuổi không vượt quá 130)."
            );
        }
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

    private String generateRandomPassword() {
        StringBuilder sb = new StringBuilder("WalkIn@9");
        for (int i = 0; i < 12; i++) {
            sb.append(TEMP_PASSWORD_CHARS.charAt(SECURE_RANDOM.nextInt(TEMP_PASSWORD_CHARS.length())));
        }
        return sb.toString();
    }

    private String normalizeEmail(String email) {
        if (email == null) {
            return null;
        }
        String trimmed = email.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
