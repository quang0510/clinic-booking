package com.clinic.booking.controller;

import com.clinic.booking.dto.leave.ApproveDoctorLeaveRequest;
import com.clinic.booking.dto.leave.CreateDoctorLeaveRequest;
import com.clinic.booking.dto.leave.DoctorLeaveImpactPreviewResponse;
import com.clinic.booking.dto.leave.DoctorLeaveResponse;
import com.clinic.booking.entity.LeaveStatus;
import com.clinic.booking.entity.LeaveType;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.DoctorLeaveService;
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
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/doctor-leaves")
@RequiredArgsConstructor
@Tag(name = "Doctor Leaves", description = "Đăng ký lịch nghỉ phép/nghỉ đột xuất bác sĩ, khóa slot BLOCKED & cảnh báo BR-13 (FR-SCH-02)")
public class DoctorLeaveController {

    private final DoctorLeaveService doctorLeaveService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR')")
    @Operation(summary = "Tra cứu danh sách lịch nghỉ bác sĩ (DOCTOR chỉ xem lịch nghỉ của chính mình)")
    public ResponseEntity<List<DoctorLeaveResponse>> listLeaves(
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) LeaveStatus status,
            @RequestParam(required = false) LeaveType leaveType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        return ResponseEntity.ok(doctorLeaveService.listLeaves(
                doctorId,
                status,
                leaveType,
                fromDate,
                toDate,
                currentUser.getId(),
                currentUser.getRole()
        ));
    }

    @GetMapping("/impact-preview")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR')")
    @Operation(summary = "Xem trước số khung giờ và lịch hẹn bị ảnh hưởng trước khi xác nhận đăng ký nghỉ (FR-SCH-02 Step 3)")
    public ResponseEntity<DoctorLeaveImpactPreviewResponse> previewImpact(
            @RequestParam(required = false) Long doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startDateTime,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endDateTime,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        return ResponseEntity.ok(doctorLeaveService.previewImpact(
                doctorId,
                startDateTime,
                endDateTime,
                currentUser.getId(),
                currentUser.getRole()
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR')")
    @Operation(summary = "Xem chi tiết một bản ghi lịch nghỉ bác sĩ")
    public ResponseEntity<DoctorLeaveResponse> getLeaveById(
            @PathVariable Long id,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        return ResponseEntity.ok(doctorLeaveService.getLeaveById(
                id,
                currentUser.getId(),
                currentUser.getRole()
        ));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'DOCTOR')")
    @Operation(summary = "Đăng ký lịch nghỉ (DOCTOR gửi PENDING; ADMIN hoặc RECEPTIONIST nghỉ đột xuất áp dụng APPROVED ngay, khóa slot BLOCKED & gửi cảnh báo BR-13)")
    public ResponseEntity<DoctorLeaveResponse> createLeave(
            @Valid @RequestBody CreateDoctorLeaveRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        DoctorLeaveResponse created = doctorLeaveService.createLeave(
                request,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Phê duyệt lịch nghỉ PENDING: khóa slot BLOCKED, cập nhật lịch hẹn & gửi thông báo BR-13")
    public ResponseEntity<DoctorLeaveResponse> approveLeave(
            @PathVariable Long id,
            @RequestBody(required = false) ApproveDoctorLeaveRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(doctorLeaveService.approveLeave(
                id,
                request,
                currentUser.getId(),
                extractClientIp(httpRequest)
        ));
    }

    @PatchMapping("/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Từ chối yêu cầu lịch nghỉ PENDING")
    public ResponseEntity<DoctorLeaveResponse> rejectLeave(
            @PathVariable Long id,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(doctorLeaveService.rejectLeave(
                id,
                currentUser.getId(),
                extractClientIp(httpRequest)
        ));
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
