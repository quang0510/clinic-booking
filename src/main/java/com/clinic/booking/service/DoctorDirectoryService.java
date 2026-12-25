package com.clinic.booking.service;

import com.clinic.booking.dto.doctor.DoctorSummaryResponse;
import com.clinic.booking.dto.doctor.TimeSlotResponse;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.TimeSlotStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.util.SqlLikeUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DoctorDirectoryService {

    public static final int PATIENT_MIN_LEAD_HOURS = 2;
    public static final int MAX_BOOKING_DAYS_AHEAD = 30;
    private static final int MAX_KEYWORD_LENGTH = 100;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private final DoctorRepository doctorRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final Clock clinicClock;

    public record DoctorSearchResult(List<DoctorSummaryResponse> items, long totalCount) {
    }

    @Transactional(readOnly = true)
    public DoctorSearchResult searchActiveDoctors(
            Long specialtyId,
            String keyword,
            LocalDate date,
            Integer page,
            Integer size,
            boolean walkInMode
    ) {
        String normalizedKeyword = normalizeKeyword(keyword);
        validatePagination(page, size);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDate today = now.toLocalDate();

        if (date != null && date.isBefore(today)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PAST_DATE_NOT_ALLOWED",
                    "Ngày khám không được nhỏ hơn ngày hiện tại."
            );
        }

        if (date != null && !walkInMode && date.isAfter(today.plusDays(MAX_BOOKING_DAYS_AHEAD))) {
            return new DoctorSearchResult(List.of(), 0);
        }

        List<Doctor> activeDoctors = doctorRepository.searchActiveDoctors(specialtyId, normalizedKeyword);
        if (activeDoctors.isEmpty()) {
            return new DoctorSearchResult(List.of(), 0);
        }

        List<Long> doctorIds = activeDoctors.stream().map(Doctor::getId).toList();
        LocalDate rangeStart = date != null ? date : today;
        LocalDate rangeEnd = date != null ? date : today.plusDays(MAX_BOOKING_DAYS_AHEAD);

        List<TimeSlot> candidateSlots = timeSlotRepository.findAvailableByDoctorIdsAndSlotDateBetween(
                doctorIds,
                rangeStart,
                rangeEnd
        );

        Map<Long, Long> availableSlotCounts = new HashMap<>();
        for (TimeSlot slot : candidateSlots) {
            if (isBookableSlot(slot, now, today, walkInMode)) {
                Long docId = slot.getDoctor().getId();
                availableSlotCounts.merge(docId, 1L, Long::sum);
            }
        }

        List<DoctorSummaryResponse> filtered = activeDoctors.stream()
                .map(doctor -> toDoctorSummary(doctor, availableSlotCounts.getOrDefault(doctor.getId(), 0L)))
                .filter(summary -> date == null || summary.availableSlotsCount() > 0)
                .toList();

        long totalCount = filtered.size();
        if (page == null && size == null) {
            return new DoctorSearchResult(filtered, totalCount);
        }

        int resolvedPage = page != null ? page : 0;
        int resolvedSize = size != null ? size : DEFAULT_PAGE_SIZE;
        long fromIndexLong = (long) resolvedPage * resolvedSize;
        if (fromIndexLong >= filtered.size()) {
            return new DoctorSearchResult(List.of(), totalCount);
        }
        int fromIndex = (int) fromIndexLong;
        int toIndex = (int) Math.min(fromIndexLong + resolvedSize, filtered.size());
        return new DoctorSearchResult(filtered.subList(fromIndex, toIndex), totalCount);
    }

    @Transactional(readOnly = true)
    public DoctorSummaryResponse getActiveDoctorById(Long doctorId, boolean walkInMode) {
        Doctor doctor = doctorRepository.findActiveById(doctorId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy bác sĩ đang hoạt động với mã " + doctorId
                ));

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDate today = now.toLocalDate();

        long availableSlotsCount = timeSlotRepository
                .findAvailableByDoctorIdAndSlotDateBetween(doctor.getId(), today, today.plusDays(MAX_BOOKING_DAYS_AHEAD))
                .stream()
                .filter(slot -> isBookableSlot(slot, now, today, walkInMode))
                .count();

        return toDoctorSummary(doctor, availableSlotsCount);
    }

    @Transactional(readOnly = true)
    public List<TimeSlotResponse> getAvailableSlots(Long doctorId, LocalDate date, boolean walkInMode) {
        if (date == null) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "MISSING_DATE",
                    "Vui lòng chọn ngày khám hợp lệ (YYYY-MM-DD)."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDate today = now.toLocalDate();

        if (date.isBefore(today)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PAST_DATE_NOT_ALLOWED",
                    "Không thể xem khung giờ khám cho ngày trong quá khứ."
            );
        }

        doctorRepository.findActiveById(doctorId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy bác sĩ đang hoạt động với mã " + doctorId
                ));

        if (!walkInMode && date.isAfter(today.plusDays(MAX_BOOKING_DAYS_AHEAD))) {
            return List.of();
        }

        return timeSlotRepository.findAvailableByDoctorIdAndSlotDate(doctorId, date)
                .stream()
                .filter(slot -> isBookableSlot(slot, now, today, walkInMode))
                .map(this::toTimeSlotResponse)
                .toList();
    }

    boolean isBookableSlot(TimeSlot slot, LocalDateTime now, LocalDate today, boolean walkInMode) {
        if (slot.getStatus() != TimeSlotStatus.AVAILABLE) {
            return false;
        }
        if (slot.getBookedCount() == null || slot.getMaxPatients() == null
                || slot.getBookedCount() >= slot.getMaxPatients()) {
            return false;
        }
        if (walkInMode) {
            LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());
            return slotEnd.isAfter(now);
        }
        if (slot.getSlotDate().isAfter(today.plusDays(MAX_BOOKING_DAYS_AHEAD))) {
            return false;
        }
        LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
        return !slotStart.isBefore(now.plusHours(PATIENT_MIN_LEAD_HOURS));
    }

    private String normalizeKeyword(String keyword) {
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
        return SqlLikeUtils.escapeLike(trimmed);
    }

    private void validatePagination(Integer page, Integer size) {
        if (page != null && page < 0) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PAGINATION",
                    "Chỉ số trang (page) phải lớn hơn hoặc bằng 0."
            );
        }
        if (size != null && (size < 1 || size > MAX_PAGE_SIZE)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PAGINATION",
                    "Kích thước trang (size) phải từ 1 đến 100."
            );
        }
    }

    private DoctorSummaryResponse toDoctorSummary(Doctor doctor, long availableSlotsCount) {
        return new DoctorSummaryResponse(
                doctor.getId(),
                doctor.getUser().getFullName(),
                doctor.getTitle(),
                doctor.getSpecialty().getId(),
                doctor.getSpecialty().getCode(),
                doctor.getSpecialty().getName(),
                doctor.getLicenseNumber(),
                doctor.getYearsOfExperience(),
                doctor.getConsultationFee(),
                doctor.getRoomNumber(),
                doctor.getBio(),
                doctor.getStatus(),
                doctor.getAvatarUrl(),
                availableSlotsCount
        );
    }

    private TimeSlotResponse toTimeSlotResponse(TimeSlot slot) {
        return new TimeSlotResponse(
                slot.getId(),
                slot.getSchedule().getId(),
                slot.getDoctor().getId(),
                slot.getSlotDate(),
                slot.getStartTime(),
                slot.getEndTime(),
                slot.getMaxPatients(),
                slot.getBookedCount(),
                slot.getStatus()
        );
    }
}
