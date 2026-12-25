package com.clinic.booking.controller;

import com.clinic.booking.dto.doctor.TimeSlotResponse;
import com.clinic.booking.dto.schedule.CreateDoctorScheduleRequest;
import com.clinic.booking.dto.schedule.CreateDoctorScheduleResponse;
import com.clinic.booking.dto.schedule.DoctorScheduleResponse;
import com.clinic.booking.dto.schedule.UpdateTimeSlotStatusRequest;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.DoctorScheduleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/schedules")
@RequiredArgsConstructor
@Tag(name = "Doctor Schedules", description = "Thiết lập ca làm việc bác sĩ, chống chồng ca BR-07 & quản lý TimeSlot (FR-SCH-01)")
public class DoctorScheduleController {

    private final DoctorScheduleService doctorScheduleService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR')")
    @Operation(summary = "Xem danh sách ca làm việc kèm lưới khung giờ khám (FR-SCH-01; DOCTOR chỉ xem lịch của chính mình)")
    public ResponseEntity<List<DoctorScheduleResponse>> listSchedules(
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate workDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        return ResponseEntity.ok(doctorScheduleService.getSchedules(
                doctorId,
                workDate,
                fromDate,
                toDate,
                currentUser != null ? currentUser.getId() : null,
                currentUser != null ? currentUser.getRole() : null
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR')")
    @Operation(summary = "Xem chi tiết một ca làm việc và danh sách khung giờ khám (DOCTOR chỉ xem ca của chính mình)")
    public ResponseEntity<DoctorScheduleResponse> getScheduleById(
            @PathVariable Long id,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        return ResponseEntity.ok(doctorScheduleService.getScheduleById(
                id,
                currentUser != null ? currentUser.getId() : null,
                currentUser != null ? currentUser.getRole() : null
        ));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
    @Operation(summary = "Tạo ca làm việc theo ngày hoặc lặp tuần, chống chồng ca BR-07 & tự sinh TimeSlot (FR-SCH-01)")
    public ResponseEntity<CreateDoctorScheduleResponse> createSchedules(
            @Valid @RequestBody CreateDoctorScheduleRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        CreateDoctorScheduleResponse created = doctorScheduleService.createSchedules(
                request,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{scheduleId}/slots/{slotId}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
    @Operation(summary = "Khóa hoặc mở khóa thủ công một khung giờ chưa có bệnh nhân đặt (FR-SCH-01 A1)")
    public ResponseEntity<TimeSlotResponse> updateSlotStatus(
            @PathVariable Long scheduleId,
            @PathVariable Long slotId,
            @Valid @RequestBody UpdateTimeSlotStatusRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        TimeSlotResponse updated = doctorScheduleService.updateSlotStatus(
                scheduleId,
                slotId,
                request,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(updated);
    }

    private String extractClientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
