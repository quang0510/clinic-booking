package com.clinic.booking.service;

import com.clinic.booking.dto.doctor.AdminDoctorResponse;
import com.clinic.booking.dto.doctor.SaveDoctorProfileRequest;
import com.clinic.booking.dto.doctor.UpdateDoctorStatusRequest;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.util.SqlLikeUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DoctorManagementService {

    private final DoctorRepository doctorRepository;
    private final UserRepository userRepository;
    private final SpecialtyRepository specialtyRepository;
    private final SystemAuditService systemAuditService;

    @Transactional(readOnly = true)
    public List<AdminDoctorResponse> searchDoctors(Long specialtyId, DoctorStatus status, String keyword) {
        String normalizedKeyword = normalizeKeyword(keyword);
        return doctorRepository.searchAdminDoctors(specialtyId, status, normalizedKeyword)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminDoctorResponse getDoctorById(Long id) {
        Doctor doctor = findDoctorOrThrow(id);
        return toResponse(doctor);
    }

    @Transactional
    public AdminDoctorResponse createDoctor(
            SaveDoctorProfileRequest request,
            Long actorUserId,
            String clientIp
    ) {
        User doctorUser = userRepository.findById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản bác sĩ."));

        if (doctorUser.getRole() != Role.DOCTOR) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "USER_NOT_DOCTOR",
                    "Tài khoản được chọn không có vai trò DOCTOR (BR-04)."
            );
        }

        DoctorStatus initialStatus = request.status() != null ? request.status() : DoctorStatus.ACTIVE;
        if (initialStatus == DoctorStatus.ACTIVE && doctorUser.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DOCTOR_USER_INACTIVE",
                    "Không thể tạo hồ sơ bác sĩ ở trạng thái ACTIVE khi tài khoản người dùng đang bị khóa."
            );
        }

        if (doctorRepository.existsByUserId(doctorUser.getId())) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "DOCTOR_PROFILE_ALREADY_EXISTS",
                    "Tài khoản bác sĩ này đã có hồ sơ chuyên môn trong hệ thống."
            );
        }

        Specialty specialty = findActiveSpecialtyOrThrow(request.specialtyId());

        String title = normalizeTrimmedLength(request.title(), 2, 50, "Học vị/chức danh");
        String licenseNumber = normalizeTrimmedLength(request.licenseNumber(), 5, 50, "Số chứng chỉ hành nghề");
        if (doctorRepository.existsByLicenseNumberIgnoreCase(licenseNumber)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "LICENSE_NUMBER_EXISTS",
                    "Số chứng chỉ hành nghề '" + licenseNumber + "' đã tồn tại trong hệ thống."
            );
        }

        Doctor doctor = Doctor.builder()
                .user(doctorUser)
                .specialty(specialty)
                .title(title)
                .licenseNumber(licenseNumber)
                .yearsOfExperience(request.yearsOfExperience())
                .consultationFee(request.consultationFee())
                .roomNumber(trimToNull(request.roomNumber()))
                .bio(trimToNull(request.bio()))
                .avatarUrl(trimToNull(request.avatarUrl()))
                .status(initialStatus)
                .build();

        Doctor saved;
        try {
            saved = doctorRepository.saveAndFlush(doctor);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "DOCTOR_PROFILE_CONFLICT",
                    "Tài khoản bác sĩ hoặc số chứng chỉ hành nghề đã tồn tại trong hệ thống."
            );
        }

        User actor = resolveActor(actorUserId);
        systemAuditService.record(
                actor,
                "CREATE_DOCTOR_PROFILE",
                "DOCTOR",
                String.valueOf(saved.getId()),
                clientIp,
                "Tạo hồ sơ bác sĩ " + saved.getTitle() + " " + doctorUser.getFullName()
                        + " (CCHN: " + saved.getLicenseNumber() + ", chuyên khoa: " + specialty.getCode() + ")"
        );

        return toResponse(saved);
    }

    @Transactional
    public AdminDoctorResponse updateDoctor(
            Long id,
            SaveDoctorProfileRequest request,
            Long actorUserId,
            String clientIp
    ) {
        Doctor doctor = findDoctorOrThrow(id);

        if (request.userId() != null && !request.userId().equals(doctor.getUser().getId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DOCTOR_USER_IMMUTABLE",
                    "Không thể thay đổi tài khoản người dùng gắn với hồ sơ bác sĩ đã tồn tại."
            );
        }

        DoctorStatus targetStatus = request.status() != null ? request.status() : doctor.getStatus();
        boolean specialtyChanged = !doctor.getSpecialty().getId().equals(request.specialtyId());
        Specialty specialty;
        if (specialtyChanged || targetStatus == DoctorStatus.ACTIVE) {
            specialty = findActiveSpecialtyOrThrow(request.specialtyId());
        } else {
            specialty = specialtyRepository.findById(request.specialtyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuyên khoa."));
        }

        String title = normalizeTrimmedLength(request.title(), 2, 50, "Học vị/chức danh");
        String licenseNumber = normalizeTrimmedLength(request.licenseNumber(), 5, 50, "Số chứng chỉ hành nghề");
        if (doctorRepository.existsByLicenseNumberIgnoreCaseAndIdNot(licenseNumber, id)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "LICENSE_NUMBER_EXISTS",
                    "Số chứng chỉ hành nghề '" + licenseNumber + "' đã thuộc về bác sĩ khác."
            );
        }

        doctor.setSpecialty(specialty);
        doctor.setTitle(title);
        doctor.setLicenseNumber(licenseNumber);
        doctor.setYearsOfExperience(request.yearsOfExperience());
        doctor.setConsultationFee(request.consultationFee());
        doctor.setRoomNumber(trimToNull(request.roomNumber()));
        doctor.setBio(trimToNull(request.bio()));
        doctor.setAvatarUrl(trimToNull(request.avatarUrl()));
        doctor.setStatus(targetStatus);

        Doctor saved = doctorRepository.saveAndFlush(doctor);

        User actor = resolveActor(actorUserId);
        systemAuditService.record(
                actor,
                "UPDATE_DOCTOR_PROFILE",
                "DOCTOR",
                String.valueOf(saved.getId()),
                clientIp,
                "Cập nhật hồ sơ bác sĩ " + saved.getTitle() + " " + saved.getUser().getFullName()
                        + " (CCHN: " + saved.getLicenseNumber() + ", chuyên khoa: " + specialty.getCode()
                        + ", status=" + saved.getStatus() + ")"
        );

        return toResponse(saved);
    }

    @Transactional
    public AdminDoctorResponse updateDoctorStatus(
            Long id,
            UpdateDoctorStatusRequest request,
            Long actorUserId,
            String clientIp
    ) {
        Doctor doctor = findDoctorOrThrow(id);
        DoctorStatus targetStatus = request.status();

        if (targetStatus == DoctorStatus.ACTIVE) {
            if (doctor.getUser().getStatus() != UserStatus.ACTIVE) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "DOCTOR_USER_INACTIVE",
                        "Không thể kích hoạt bác sĩ khi tài khoản người dùng đang bị khóa."
                );
            }
            if (!Boolean.TRUE.equals(doctor.getSpecialty().getIsActive())) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "SPECIALTY_INACTIVE",
                        "Không thể kích hoạt bác sĩ khi chuyên khoa '" + doctor.getSpecialty().getName()
                                + "' đang ngừng hoạt động (BR-06)."
                );
            }
        }

        doctor.setStatus(targetStatus);
        Doctor saved = doctorRepository.saveAndFlush(doctor);

        User actor = resolveActor(actorUserId);
        systemAuditService.record(
                actor,
                "UPDATE_DOCTOR_STATUS",
                "DOCTOR",
                String.valueOf(saved.getId()),
                clientIp,
                "Chuyển trạng thái bác sĩ " + saved.getUser().getFullName() + " sang " + targetStatus
        );

        return toResponse(saved);
    }

    private Doctor findDoctorOrThrow(Long id) {
        return doctorRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ bác sĩ."));
    }

    private Specialty findActiveSpecialtyOrThrow(Long specialtyId) {
        Specialty specialty = specialtyRepository.findById(specialtyId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuyên khoa."));
        if (!Boolean.TRUE.equals(specialty.getIsActive())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SPECIALTY_INACTIVE",
                    "Chuyên khoa '" + specialty.getName() + "' đang ngừng hoạt động, không thể gán cho bác sĩ (BR-06)."
            );
        }
        return specialty;
    }

    private AdminDoctorResponse toResponse(Doctor doctor) {
        User user = doctor.getUser();
        Specialty specialty = doctor.getSpecialty();
        return new AdminDoctorResponse(
                doctor.getId(),
                user.getId(),
                user.getEmail(),
                user.getPhone(),
                user.getFullName(),
                doctor.getTitle(),
                specialty.getId(),
                specialty.getCode(),
                specialty.getName(),
                doctor.getLicenseNumber(),
                doctor.getYearsOfExperience(),
                doctor.getConsultationFee(),
                doctor.getRoomNumber(),
                doctor.getBio(),
                doctor.getAvatarUrl(),
                doctor.getStatus(),
                doctor.getCreatedAt(),
                doctor.getUpdatedAt()
        );
    }

    private String normalizeKeyword(String keyword) {
        if (keyword == null) {
            return null;
        }
        String trimmed = keyword.trim();
        if (trimmed.length() > 100) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_KEYWORD",
                    "Từ khóa tìm kiếm không được vượt quá 100 ký tự."
            );
        }
        return trimmed.isEmpty() ? null : SqlLikeUtils.escapeLike(trimmed);
    }

    private String normalizeTrimmedLength(String value, int min, int max, String label) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.length() < min || trimmed.length() > max) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    label + " phải từ " + min + " đến " + max + " ký tự."
            );
        }
        return trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private User resolveActor(Long actorUserId) {
        if (actorUserId == null) {
            return null;
        }
        return userRepository.findById(actorUserId).orElse(null);
    }
}
