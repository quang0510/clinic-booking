package com.clinic.booking.service;

import com.clinic.booking.dto.patient.PatientProfileResponse;
import com.clinic.booking.dto.patient.UpdatePatientProfileRequest;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.User;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;

@Service
@RequiredArgsConstructor
public class PatientProfileService {

    private static final int MIN_BIRTH_YEAR = 1900;
    private static final int MAX_PATIENT_AGE = 130;
    private static final String DEFAULT_BLOOD_TYPE = "UNKNOWN";

    private final PatientRepository patientRepository;
    private final UserRepository userRepository;
    private final SystemAuditService systemAuditService;
    private final Clock clinicClock;

    @Transactional(readOnly = true)
    public PatientProfileResponse getMyProfile(Long userId) {
        Patient patient = findPatientByUserId(userId);
        return PatientProfileResponse.from(patient);
    }

    @Transactional
    public PatientProfileResponse updateMyProfile(
            Long userId,
            UpdatePatientProfileRequest request,
            String clientIp
    ) {
        Patient patient = findPatientByUserId(userId);
        validateDateOfBirth(request.dateOfBirth());

        String normalizedFullName = request.fullName().trim();
        if (normalizedFullName.length() < 2 || normalizedFullName.length() > 100) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Họ tên phải có độ dài từ 2 đến 100 ký tự."
            );
        }
        String normalizedPhone = request.phone().trim();
        String normalizedBloodType = (request.bloodType() == null || request.bloodType().isBlank())
                ? DEFAULT_BLOOD_TYPE
                : request.bloodType().trim().toUpperCase(java.util.Locale.ROOT);

        patient.setFullName(normalizedFullName);
        patient.setPhone(normalizedPhone);
        patient.setDateOfBirth(request.dateOfBirth());
        patient.setGender(request.gender());
        patient.setAddress(trimToNull(request.address()));
        patient.setBloodType(normalizedBloodType);
        patient.setAllergies(trimToNull(request.allergies()));
        patient.setChronicConditions(trimToNull(request.chronicConditions()));
        patient.setEmergencyContactName(trimToNull(request.emergencyContactName()));
        patient.setEmergencyContactPhone(trimToNull(request.emergencyContactPhone()));

        User user = patient.getUser();
        if (user != null) {
            user.setFullName(normalizedFullName);
            user.setPhone(normalizedPhone);
            userRepository.save(user);
        }

        Patient savedPatient = patientRepository.saveAndFlush(patient);
        systemAuditService.record(
                user,
                "UPDATE_PATIENT_PROFILE",
                "PATIENTS",
                String.valueOf(savedPatient.getId()),
                clientIp,
                "Bệnh nhân cập nhật hồ sơ cá nhân (" + savedPatient.getPatientCode() + ")."
        );

        return PatientProfileResponse.from(savedPatient);
    }

    private Patient findPatientByUserId(Long userId) {
        return patientRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy hồ sơ bệnh nhân tương ứng với tài khoản hiện tại."
                ));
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

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
