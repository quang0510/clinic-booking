package com.clinic.booking.service;

import com.clinic.booking.dto.doctor.TimeSlotResponse;
import com.clinic.booking.dto.schedule.CreateDoctorScheduleRequest;
import com.clinic.booking.dto.schedule.CreateDoctorScheduleResponse;
import com.clinic.booking.dto.schedule.DoctorScheduleResponse;
import com.clinic.booking.dto.schedule.ScheduleCreationMode;
import com.clinic.booking.dto.schedule.UpdateTimeSlotStatusRequest;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.TimeSlotStatus;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.DoctorScheduleRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class DoctorScheduleService {

    public static final Set<Integer> ALLOWED_SLOT_DURATIONS = Set.of(15, 20, 30, 45, 60);
    public static final int MIN_PATIENTS_PER_SLOT = 1;
    public static final int MAX_PATIENTS_PER_SLOT = 3;
    public static final int MAX_RANGE_DAYS = 90;

    private final DoctorScheduleRepository doctorScheduleRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final DoctorRepository doctorRepository;
    private final UserRepository userRepository;
    private final SystemAuditService systemAuditService;
    private final Clock clinicClock;

    @Transactional(readOnly = true)
    public List<DoctorScheduleResponse> getSchedules(
            Long doctorId,
            LocalDate workDate,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_RANGE",
                    "Ngày kết thúc (toDate) không được nhỏ hơn ngày bắt đầu (fromDate)."
            );
        }

        List<DoctorSchedule> schedules = doctorScheduleRepository.searchSchedules(
                doctorId,
                workDate,
                fromDate,
                toDate
        );
        if (schedules.isEmpty()) {
            return List.of();
        }

        List<Long> scheduleIds = schedules.stream().map(DoctorSchedule::getId).toList();
        List<TimeSlot> allSlots = timeSlotRepository.findByScheduleIdInOrderBySlotDateAscStartTimeAsc(scheduleIds);

        Map<Long, List<TimeSlot>> slotsByScheduleId = new LinkedHashMap<>();
        for (TimeSlot slot : allSlots) {
            slotsByScheduleId
                    .computeIfAbsent(slot.getSchedule().getId(), ignored -> new ArrayList<>())
                    .add(slot);
        }

        return schedules.stream()
                .map(schedule -> toScheduleResponse(
                        schedule,
                        slotsByScheduleId.getOrDefault(schedule.getId(), List.of())
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public DoctorScheduleResponse getScheduleById(Long scheduleId) {
        DoctorSchedule schedule = doctorScheduleRepository.findWithDetailsById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca làm việc với mã " + scheduleId));
        List<TimeSlot> slots = timeSlotRepository.findByScheduleIdOrderByStartTimeAsc(scheduleId);
        return toScheduleResponse(schedule, slots);
    }

    @Transactional
    public CreateDoctorScheduleResponse createSchedules(
            CreateDoctorScheduleRequest request,
            Long actorUserId,
            String clientIp
    ) {
        Doctor doctor = doctorRepository.findWithDetailsById(request.doctorId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy hồ sơ bác sĩ với mã " + request.doctorId()
                ));

        validateDoctorActive(doctor);
        validateTimeAndSlotConfig(request);

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDate today = now.toLocalDate();
        List<LocalDate> targetDates = resolveTargetDates(request, today);

        // Nếu tạo ca cho ngày hôm nay, không cho phép ca đã kết thúc trong quá khứ
        for (LocalDate date : targetDates) {
            if (date.equals(today) && !request.endTime().isAfter(now.toLocalTime())) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "PAST_TIME_NOT_ALLOWED",
                        "Giờ kết thúc ca làm việc hôm nay phải lớn hơn thời điểm hiện tại."
                );
            }
        }

        // Kiểm tra toàn bộ xung đột trước khi lưu (atomic) theo BR-07 & FR-SCH-01 bước 3
        String doctorDisplayName = formatDoctorName(doctor);
        for (LocalDate date : targetDates) {
            List<DoctorSchedule> overlappingSchedules = doctorScheduleRepository.findOverlappingSchedules(
                    doctor.getId(),
                    date,
                    request.startTime(),
                    request.endTime()
            );
            if (!overlappingSchedules.isEmpty()) {
                DoctorSchedule existing = overlappingSchedules.get(0);
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "SCHEDULE_OVERLAP",
                        "Ca mới " + request.startTime() + "–" + request.endTime()
                                + " giao nhau với ca đã có " + existing.getStartTime() + "–" + existing.getEndTime()
                                + " ngày " + date + " của " + doctorDisplayName + " (BR-07)."
                );
            }

            LocalDateTime windowStart = LocalDateTime.of(date, request.startTime());
            LocalDateTime windowEnd = LocalDateTime.of(date, request.endTime());
            long overlappingLeaves = doctorScheduleRepository.countOverlappingApprovedLeaves(
                    doctor.getId(),
                    windowStart,
                    windowEnd
            );
            if (overlappingLeaves > 0) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "OVERLAPS_APPROVED_LEAVE",
                        "Bác sĩ " + doctorDisplayName + " đã có lịch nghỉ được duyệt trùng thời gian vào ngày "
                                + date + " (BR-07)."
                );
            }
        }

        User actor = resolveActor(actorUserId);
        List<DoctorScheduleResponse> createdResponses = new ArrayList<>(targetDates.size());
        int totalGeneratedSlots = 0;

        for (LocalDate date : targetDates) {
            DoctorSchedule schedule = DoctorSchedule.builder()
                    .doctor(doctor)
                    .workDate(date)
                    .startTime(request.startTime())
                    .endTime(request.endTime())
                    .slotDurationMinutes(request.slotDurationMinutes())
                    .maxPatientsPerSlot(request.maxPatientsPerSlot())
                    .createdBy(actor)
                    .build();

            DoctorSchedule savedSchedule = doctorScheduleRepository.save(schedule);
            List<TimeSlot> generatedSlots = generateTimeSlots(savedSchedule, doctor);
            List<TimeSlot> savedSlots = timeSlotRepository.saveAll(generatedSlots);

            totalGeneratedSlots += savedSlots.size();
            createdResponses.add(toScheduleResponse(savedSchedule, savedSlots));
        }

        String entityId = createdResponses.size() == 1
                ? String.valueOf(createdResponses.get(0).id())
                : createdResponses.get(0).id() + ".." + createdResponses.get(createdResponses.size() - 1).id();

        systemAuditService.record(
                actor,
                "CREATE_DOCTOR_SCHEDULE",
                "DOCTOR_SCHEDULE",
                entityId,
                clientIp,
                "Tạo " + createdResponses.size() + " ca làm việc cho " + doctorDisplayName
                        + " (" + targetDates.get(0)
                        + (targetDates.size() > 1 ? " đến " + targetDates.get(targetDates.size() - 1) : "")
                        + ", " + request.startTime() + "–" + request.endTime()
                        + ", " + request.slotDurationMinutes() + "p/slot, max=" + request.maxPatientsPerSlot()
                        + "), tổng " + totalGeneratedSlots + " khung giờ."
        );

        return new CreateDoctorScheduleResponse(createdResponses, totalGeneratedSlots);
    }

    @Transactional
    public TimeSlotResponse updateSlotStatus(
            Long scheduleId,
            Long slotId,
            UpdateTimeSlotStatusRequest request,
            Long actorUserId,
            String clientIp
    ) {
        if (request.status() != TimeSlotStatus.AVAILABLE && request.status() != TimeSlotStatus.BLOCKED) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SLOT_STATUS",
                    "Chỉ cho phép chuyển trạng thái thủ công sang AVAILABLE hoặc BLOCKED (FR-SCH-01 A1)."
            );
        }

        doctorScheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca làm việc với mã " + scheduleId));

        TimeSlot slot = timeSlotRepository.findByIdAndScheduleId(slotId, scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy khung giờ với mã " + slotId + " thuộc ca làm việc " + scheduleId
                ));

        if (slot.getBookedCount() != null && slot.getBookedCount() > 0) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SLOT_HAS_BOOKINGS",
                    "Không thể khóa hoặc mở khóa thủ công khung giờ đã có bệnh nhân đặt lịch (FR-SCH-01 A1)."
            );
        }

        LocalDateTime now = LocalDateTime.now(clinicClock);
        LocalDateTime slotEnd = LocalDateTime.of(slot.getSlotDate(), slot.getEndTime());
        if (!slotEnd.isAfter(now)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PAST_SLOT_IMMUTABLE",
                    "Không thể thay đổi trạng thái khung giờ đã qua."
            );
        }

        if (request.status() == TimeSlotStatus.AVAILABLE) {
            LocalDateTime slotStart = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
            long overlappingLeaves = doctorScheduleRepository.countOverlappingApprovedLeaves(
                    slot.getDoctor().getId(),
                    slotStart,
                    slotEnd
            );
            if (overlappingLeaves > 0) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "OVERLAPS_APPROVED_LEAVE",
                        "Không thể mở khóa khung giờ đang nằm trong lịch nghỉ đã duyệt của bác sĩ."
                );
            }
        }

        TimeSlotStatus previousStatus = slot.getStatus();
        slot.setStatus(request.status());
        TimeSlot savedSlot = timeSlotRepository.save(slot);

        User actor = resolveActor(actorUserId);
        systemAuditService.record(
                actor,
                "UPDATE_TIME_SLOT_STATUS",
                "TIME_SLOT",
                String.valueOf(savedSlot.getId()),
                clientIp,
                "Đổi trạng thái khung giờ #" + savedSlot.getId()
                        + " (" + savedSlot.getSlotDate() + " " + savedSlot.getStartTime() + "–" + savedSlot.getEndTime() + ")"
                        + " từ " + previousStatus + " sang " + savedSlot.getStatus()
        );

        return toTimeSlotResponse(savedSlot);
    }

    private void validateDoctorActive(Doctor doctor) {
        if (doctor.getStatus() != DoctorStatus.ACTIVE
                || doctor.getUser() == null
                || doctor.getUser().getStatus() != UserStatus.ACTIVE
                || doctor.getSpecialty() == null
                || !Boolean.TRUE.equals(doctor.getSpecialty().getIsActive())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DOCTOR_INACTIVE",
                    "Chỉ được thiết lập ca làm việc cho bác sĩ đang ở trạng thái ACTIVE thuộc chuyên khoa đang hoạt động (FR-SCH-01)."
            );
        }
    }

    private void validateTimeAndSlotConfig(CreateDoctorScheduleRequest request) {
        if (!ALLOWED_SLOT_DURATIONS.contains(request.slotDurationMinutes())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SLOT_DURATION",
                    "Thời lượng khung giờ khám chỉ hỗ trợ 15, 20, 30, 45 hoặc 60 phút (FR-SCH-01)."
            );
        }
        if (request.maxPatientsPerSlot() < MIN_PATIENTS_PER_SLOT || request.maxPatientsPerSlot() > MAX_PATIENTS_PER_SLOT) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_MAX_PATIENTS",
                    "Số bệnh nhân tối đa mỗi khung giờ phải từ 1 đến 3 (BR-07)."
            );
        }
        if (!request.endTime().isAfter(request.startTime())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TIME_RANGE",
                    "Giờ kết thúc ca phải lớn hơn giờ bắt đầu ca (FR-SCH-01 E2)."
            );
        }
        long shiftMinutes = Duration.between(request.startTime(), request.endTime()).toMinutes();
        if (shiftMinutes < request.slotDurationMinutes()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SHIFT_SHORTER_THAN_SLOT",
                    "Tổng thời lượng ca làm việc (" + shiftMinutes + " phút) phải lớn hơn hoặc bằng thời lượng mỗi slot ("
                            + request.slotDurationMinutes() + " phút) (FR-SCH-01 E2)."
            );
        }
    }

    private List<LocalDate> resolveTargetDates(CreateDoctorScheduleRequest request, LocalDate today) {
        ScheduleCreationMode mode = request.mode();
        if (mode == null) {
            mode = request.toDate() != null ? ScheduleCreationMode.RANGE : ScheduleCreationMode.SINGLE;
        }

        LocalDate fromDate = request.workDate();
        if (fromDate.isBefore(today)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "PAST_DATE_NOT_ALLOWED",
                    "Không thể tạo ca làm việc cho ngày trong quá khứ (FR-SCH-01 E3)."
            );
        }

        if (mode == ScheduleCreationMode.SINGLE) {
            return List.of(fromDate);
        }

        LocalDate toDate = request.toDate();
        if (toDate == null || toDate.isBefore(fromDate)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_RANGE",
                    "Ngày kết thúc (toDate) phải lớn hơn hoặc bằng ngày bắt đầu (workDate)."
            );
        }

        long spanDays = ChronoUnit.DAYS.between(fromDate, toDate);
        if (spanDays > MAX_RANGE_DAYS) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DATE_RANGE_TOO_LONG",
                    "Khoảng ngày tạo lịch lặp không được vượt quá " + MAX_RANGE_DAYS + " ngày."
            );
        }

        List<Integer> rawDays = request.daysOfWeek();
        if (rawDays == null || rawDays.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DAYS_OF_WEEK",
                    "Vui lòng chọn ít nhất một thứ trong tuần khi tạo lịch lặp."
            );
        }

        Set<Integer> allowedDays = new HashSet<>();
        for (Integer day : rawDays) {
            if (day == null || day < 0 || day > 6) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_DAYS_OF_WEEK",
                        "Giá trị thứ trong tuần phải nằm trong khoảng 0 (Chủ nhật) đến 6 (Thứ 7)."
                );
            }
            allowedDays.add(day);
        }

        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate cursor = fromDate; !cursor.isAfter(toDate); cursor = cursor.plusDays(1)) {
            int jsDayOfWeek = cursor.getDayOfWeek().getValue() % 7; // SUNDAY=7 -> 0, MONDAY=1 -> 1 .. SATURDAY=6 -> 6
            if (allowedDays.contains(jsDayOfWeek)) {
                dates.add(cursor);
            }
        }

        if (dates.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "NO_MATCHING_WORK_DAYS",
                    "Không có ngày nào khớp với các thứ trong tuần đã chọn trong khoảng ngày này."
            );
        }
        return dates;
    }

    private List<TimeSlot> generateTimeSlots(DoctorSchedule schedule, Doctor doctor) {
        int startMin = schedule.getStartTime().getHour() * 60 + schedule.getStartTime().getMinute();
        int endMin = schedule.getEndTime().getHour() * 60 + schedule.getEndTime().getMinute();
        int duration = schedule.getSlotDurationMinutes();

        List<TimeSlot> slots = new ArrayList<>();
        for (int cursor = startMin; cursor + duration <= endMin; cursor += duration) {
            LocalTime slotStart = LocalTime.of(cursor / 60, cursor % 60);
            int next = cursor + duration;
            LocalTime slotEnd = LocalTime.of(next / 60, next % 60);

            slots.add(TimeSlot.builder()
                    .schedule(schedule)
                    .doctor(doctor)
                    .slotDate(schedule.getWorkDate())
                    .startTime(slotStart)
                    .endTime(slotEnd)
                    .maxPatients(schedule.getMaxPatientsPerSlot())
                    .bookedCount(0)
                    .status(TimeSlotStatus.AVAILABLE)
                    .build());
        }
        return slots;
    }

    private User resolveActor(Long actorUserId) {
        if (actorUserId == null) {
            return null;
        }
        return userRepository.findById(actorUserId).orElse(null);
    }

    private DoctorScheduleResponse toScheduleResponse(DoctorSchedule schedule, List<TimeSlot> slots) {
        Doctor doctor = schedule.getDoctor();
        int availableCount = 0;
        int bookedCount = 0;
        int blockedCount = 0;

        List<TimeSlotResponse> slotResponses = new ArrayList<>(slots.size());
        for (TimeSlot slot : slots) {
            int booked = slot.getBookedCount() != null ? slot.getBookedCount() : 0;
            int max = slot.getMaxPatients() != null ? slot.getMaxPatients() : 1;
            if (slot.getStatus() == TimeSlotStatus.BLOCKED) {
                blockedCount++;
            } else if (slot.getStatus() == TimeSlotStatus.AVAILABLE && booked < max) {
                availableCount++;
            }
            if (booked > 0 || slot.getStatus() == TimeSlotStatus.FULL) {
                bookedCount++;
            }
            slotResponses.add(toTimeSlotResponse(slot));
        }

        return new DoctorScheduleResponse(
                schedule.getId(),
                doctor.getId(),
                formatDoctorName(doctor),
                doctor.getSpecialty().getName(),
                doctor.getRoomNumber(),
                schedule.getWorkDate(),
                schedule.getStartTime(),
                schedule.getEndTime(),
                schedule.getSlotDurationMinutes(),
                schedule.getMaxPatientsPerSlot(),
                slotResponses.size(),
                availableCount,
                bookedCount,
                blockedCount,
                slotResponses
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

    private String formatDoctorName(Doctor doctor) {
        String fullName = doctor.getUser().getFullName();
        if (doctor.getTitle() == null || doctor.getTitle().isBlank()) {
            return fullName;
        }
        return doctor.getTitle().trim() + " " + fullName;
    }
}
