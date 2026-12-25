package com.clinic.booking.service;

import com.clinic.booking.dto.SpecialtyResponse;
import com.clinic.booking.dto.specialty.AdminSpecialtyResponse;
import com.clinic.booking.dto.specialty.SaveSpecialtyRequest;
import com.clinic.booking.dto.specialty.UpdateSpecialtyStatusRequest;
import com.clinic.booking.entity.DoctorStatus;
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

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SpecialtyService {

    private final SpecialtyRepository specialtyRepository;
    private final DoctorRepository doctorRepository;
    private final UserRepository userRepository;
    private final SystemAuditService systemAuditService;
    private final Clock clinicClock;

    @Transactional(readOnly = true)
    public List<SpecialtyResponse> getActiveSpecialties() {
        Map<Long, Long> activeDoctorCounts = toCountMap(doctorRepository.countActiveDoctorsGroupedBySpecialty());
        return specialtyRepository.findAllByIsActiveTrueOrderByNameAsc()
                .stream()
                .map(s -> new SpecialtyResponse(
                        s.getId(),
                        s.getCode(),
                        s.getName(),
                        s.getDescription(),
                        s.getIsActive(),
                        activeDoctorCounts.getOrDefault(s.getId(), 0L)
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public SpecialtyResponse getPublicSpecialtyById(Long id) {
        Specialty specialty = specialtyRepository.findById(id)
                .filter(s -> Boolean.TRUE.equals(s.getIsActive()))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuyên khoa."));
        long activeDoctorCount = doctorRepository.countActiveBookableDoctorsBySpecialtyId(
                specialty.getId(),
                DoctorStatus.ACTIVE,
                UserStatus.ACTIVE
        );
        return new SpecialtyResponse(
                specialty.getId(),
                specialty.getCode(),
                specialty.getName(),
                specialty.getDescription(),
                specialty.getIsActive(),
                activeDoctorCount
        );
    }

    @Transactional(readOnly = true)
    public List<AdminSpecialtyResponse> searchAdminSpecialties(String keyword, Boolean isActive) {
        String normalizedKeyword = normalizeKeyword(keyword);
        List<Specialty> specialties = specialtyRepository.searchSpecialties(normalizedKeyword, isActive);

        Map<Long, Long> doctorCounts = toCountMap(doctorRepository.countDoctorsGroupedBySpecialty());
        LocalDate today = LocalDate.now(clinicClock);
        LocalTime nowTime = LocalTime.now(clinicClock);
        Map<Long, Long> upcomingCounts = toCountMap(
                specialtyRepository.countUpcomingAppointmentsGroupedBySpecialty(today, nowTime)
        );

        return specialties.stream()
                .map(s -> toAdminResponse(
                        s,
                        doctorCounts.getOrDefault(s.getId(), 0L),
                        upcomingCounts.getOrDefault(s.getId(), 0L)
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminSpecialtyResponse getAdminSpecialtyById(Long id) {
        Specialty specialty = findSpecialtyOrThrow(id);
        return toAdminResponse(specialty);
    }

    @Transactional
    public AdminSpecialtyResponse createSpecialty(
            SaveSpecialtyRequest request,
            Long actorUserId,
            String clientIp
    ) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        String name = request.name().trim();
        String description = request.description().trim();
        validateTrimmedFields(code, name, description);

        if (specialtyRepository.existsByCodeIgnoreCase(code)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPECIALTY_CODE_EXISTS",
                    "Mã chuyên khoa '" + code + "' đã tồn tại trong hệ thống."
            );
        }
        if (specialtyRepository.existsByNameIgnoreCase(name)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPECIALTY_NAME_EXISTS",
                    "Tên chuyên khoa '" + name + "' đã tồn tại trong hệ thống."
            );
        }

        Specialty specialty = Specialty.builder()
                .code(code)
                .name(name)
                .description(description)
                .isActive(request.isActive() != null ? request.isActive() : Boolean.TRUE)
                .build();

        Specialty saved;
        try {
            saved = specialtyRepository.saveAndFlush(specialty);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPECIALTY_ALREADY_EXISTS",
                    "Mã hoặc tên chuyên khoa đã tồn tại trong hệ thống."
            );
        }

        User actor = resolveActor(actorUserId);
        systemAuditService.record(
                actor,
                "CREATE_SPECIALTY",
                "SPECIALTY",
                String.valueOf(saved.getId()),
                clientIp,
                "Tạo chuyên khoa " + saved.getCode() + " (" + saved.getName() + ")"
        );

        return toAdminResponse(saved, 0L, 0L);
    }

    @Transactional
    public AdminSpecialtyResponse updateSpecialty(
            Long id,
            SaveSpecialtyRequest request,
            Long actorUserId,
            String clientIp
    ) {
        Specialty specialty = findSpecialtyOrThrow(id);
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        String name = request.name().trim();
        String description = request.description().trim();
        validateTrimmedFields(code, name, description);

        if (specialtyRepository.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPECIALTY_CODE_EXISTS",
                    "Mã chuyên khoa '" + code + "' đã tồn tại trong hệ thống."
            );
        }
        if (specialtyRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPECIALTY_NAME_EXISTS",
                    "Tên chuyên khoa '" + name + "' đã tồn tại trong hệ thống."
            );
        }

        if (Boolean.FALSE.equals(request.isActive()) && Boolean.TRUE.equals(specialty.getIsActive())) {
            assertNoUpcomingAppointments(specialty);
        }

        specialty.setCode(code);
        specialty.setName(name);
        specialty.setDescription(description);
        if (request.isActive() != null) {
            specialty.setIsActive(request.isActive());
        }

        Specialty saved;
        try {
            saved = specialtyRepository.saveAndFlush(specialty);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPECIALTY_ALREADY_EXISTS",
                    "Mã hoặc tên chuyên khoa đã tồn tại trong hệ thống."
            );
        }

        User actor = resolveActor(actorUserId);
        systemAuditService.record(
                actor,
                "UPDATE_SPECIALTY",
                "SPECIALTY",
                String.valueOf(saved.getId()),
                clientIp,
                "Cập nhật chuyên khoa " + saved.getCode() + " (" + saved.getName() + "), isActive=" + saved.getIsActive()
        );

        return toAdminResponse(saved);
    }

    @Transactional
    public AdminSpecialtyResponse updateSpecialtyStatus(
            Long id,
            UpdateSpecialtyStatusRequest request,
            Long actorUserId,
            String clientIp
    ) {
        Specialty specialty = findSpecialtyOrThrow(id);
        boolean targetActive = Boolean.TRUE.equals(request.isActive());

        if (!targetActive && Boolean.TRUE.equals(specialty.getIsActive())) {
            assertNoUpcomingAppointments(specialty);
        }

        specialty.setIsActive(targetActive);
        Specialty saved = specialtyRepository.saveAndFlush(specialty);

        User actor = resolveActor(actorUserId);
        systemAuditService.record(
                actor,
                "UPDATE_SPECIALTY_STATUS",
                "SPECIALTY",
                String.valueOf(saved.getId()),
                clientIp,
                "Chuyển trạng thái chuyên khoa " + saved.getCode() + " sang " + (targetActive ? "ACTIVE" : "INACTIVE")
        );

        return toAdminResponse(saved);
    }

    private void validateTrimmedFields(String code, String name, String description) {
        if (code.length() < 2 || code.length() > 50 || !code.matches("^[A-Z0-9_]+$")) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SPECIALTY_CODE",
                    "Mã chuyên khoa phải từ 2 đến 50 ký tự (chỉ gồm A-Z, 0-9, dấu gạch dưới)."
            );
        }
        if (name.length() < 2 || name.length() > 100) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SPECIALTY_NAME",
                    "Tên chuyên khoa phải từ 2 đến 100 ký tự."
            );
        }
        if (description.length() < 10 || description.length() > 1000) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SPECIALTY_DESCRIPTION",
                    "Mô tả chuyên khoa phải từ 10 đến 1000 ký tự."
            );
        }
    }

    private void assertNoUpcomingAppointments(Specialty specialty) {
        LocalDate today = LocalDate.now(clinicClock);
        LocalTime nowTime = LocalTime.now(clinicClock);
        long upcomingCount = specialtyRepository.countUpcomingAppointmentsBySpecialtyId(
                specialty.getId(),
                today,
                nowTime
        );
        if (upcomingCount > 0) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SPECIALTY_HAS_UPCOMING_APPOINTMENTS",
                    "Không thể ngừng hoạt động chuyên khoa '" + specialty.getName()
                            + "' vì đang có " + upcomingCount
                            + " lịch khám PENDING/CONFIRMED/CHECKED_IN đang diễn ra hoặc trong tương lai (BR-06). Vui lòng xử lý hoặc hủy các lịch khám này trước."
            );
        }
    }

    private Specialty findSpecialtyOrThrow(Long id) {
        return specialtyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuyên khoa."));
    }

    private AdminSpecialtyResponse toAdminResponse(Specialty specialty) {
        long doctorCount = doctorRepository.countBySpecialtyId(specialty.getId());
        long upcomingCount = specialtyRepository.countUpcomingAppointmentsBySpecialtyId(
                specialty.getId(),
                LocalDate.now(clinicClock),
                LocalTime.now(clinicClock)
        );
        return toAdminResponse(specialty, doctorCount, upcomingCount);
    }

    private AdminSpecialtyResponse toAdminResponse(
            Specialty specialty,
            long doctorCount,
            long upcomingAppointmentCount
    ) {
        return new AdminSpecialtyResponse(
                specialty.getId(),
                specialty.getCode(),
                specialty.getName(),
                specialty.getDescription(),
                specialty.getIsActive(),
                doctorCount,
                upcomingAppointmentCount,
                specialty.getCreatedAt(),
                specialty.getUpdatedAt()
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

    private Map<Long, Long> toCountMap(List<Object[]> rows) {
        Map<Long, Long> result = new HashMap<>();
        if (rows == null) {
            return result;
        }
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] != null && row[1] != null) {
                long key = ((Number) row[0]).longValue();
                long count = ((Number) row[1]).longValue();
                result.put(key, count);
            }
        }
        return result;
    }

    private User resolveActor(Long actorUserId) {
        if (actorUserId == null) {
            return null;
        }
        return userRepository.findById(actorUserId).orElse(null);
    }
}
