package com.clinic.booking.controller;

import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.appointment.AppointmentResponse;
import com.clinic.booking.dto.appointment.CancelAppointmentRequest;
import com.clinic.booking.dto.appointment.CheckInAppointmentRequest;
import com.clinic.booking.dto.appointment.CompleteAppointmentRequest;
import com.clinic.booking.dto.appointment.CreateAppointmentRequest;
import com.clinic.booking.dto.appointment.MarkNoShowRequest;
import com.clinic.booking.dto.appointment.RejectAppointmentRequest;
import com.clinic.booking.dto.appointment.RescheduleAppointmentRequest;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.AppointmentService;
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

@RestController
@RequestMapping("/api/v1/appointments")
@RequiredArgsConstructor
@Tag(name = "Appointments", description = "Đặt lịch khám mới, điều phối và quản lý vòng đời lịch hẹn (FR-BOK-01..04, FR-APT-01..03)")
public class AppointmentController {

    private final AppointmentService appointmentService;

    @PostMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'RECEPTIONIST')")
    @Operation(summary = "Đặt lịch khám mới với Optimistic Lock chống double-booking (FR-BOK-01, BR-08..BR-10)")
    public ResponseEntity<AppointmentResponse> createAppointment(
            @Valid @RequestBody CreateAppointmentRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        AppointmentResponse response = appointmentService.createAppointment(
                request,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR', 'RECEPTIONIST', 'ADMIN')")
    @Operation(summary = "Xem danh sách lịch khám có phân trang, tự động lọc theo vai trò chống IDOR (FR-BOK-02)")
    public ResponseEntity<PageResponse<AppointmentResponse>> getAppointments(
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        PageResponse<AppointmentResponse> response = appointmentService.getAppointments(
                currentUser.getId(),
                currentUser.getRole(),
                tab,
                status,
                date,
                fromDate,
                toDate,
                doctorId,
                patientId,
                keyword,
                page,
                size
        );
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR', 'RECEPTIONIST', 'ADMIN')")
    @Operation(summary = "Xem chi tiết lịch khám có kiểm tra chống IDOR (FR-BOK-02, BR-18)")
    public ResponseEntity<AppointmentResponse> getAppointmentDetail(
            @PathVariable Long id,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        AppointmentResponse response = appointmentService.getAppointmentDetail(
                id,
                currentUser.getId(),
                currentUser.getRole()
        );
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('PATIENT', 'RECEPTIONIST')")
    @Operation(summary = "Hủy lịch khám, giải phóng khung giờ và kiểm tra quy tắc trước 4 giờ (FR-BOK-03, BR-11, BR-14)")
    public ResponseEntity<AppointmentResponse> cancelAppointment(
            @PathVariable Long id,
            @Valid @RequestBody CancelAppointmentRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        AppointmentResponse response = appointmentService.cancelAppointment(
                id,
                request,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/reschedule")
    @PreAuthorize("hasAnyRole('PATIENT', 'RECEPTIONIST')")
    @Operation(summary = "Đổi lịch khám nguyên tử: giữ slot mới trước rồi trả slot cũ, tối đa 2 lần (FR-BOK-04, BR-12)")
    public ResponseEntity<AppointmentResponse> rescheduleAppointment(
            @PathVariable Long id,
            @Valid @RequestBody RescheduleAppointmentRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        AppointmentResponse response = appointmentService.rescheduleAppointment(
                id,
                request,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/confirm")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    @Operation(summary = "Xác nhận lịch khám chờ duyệt PENDING -> CONFIRMED (FR-APT-01, BR-14)")
    public ResponseEntity<AppointmentResponse> confirmAppointment(
            @PathVariable Long id,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        AppointmentResponse response = appointmentService.confirmAppointment(
                id,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    @Operation(summary = "Từ chối lịch khám chờ duyệt PENDING -> REJECTED kèm lý do và giải phóng slot (FR-APT-01, BR-14)")
    public ResponseEntity<AppointmentResponse> rejectAppointment(
            @PathVariable Long id,
            @Valid @RequestBody RejectAppointmentRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        AppointmentResponse response = appointmentService.rejectAppointment(
                id,
                request,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/check-in")
    @PreAuthorize("hasRole('RECEPTIONIST')")
    @Operation(summary = "Check-in bệnh nhân CONFIRMED -> CHECKED_IN và cấp số thứ tự trong ca (FR-APT-02, BR-14, BR-15)")
    public ResponseEntity<AppointmentResponse> checkInAppointment(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CheckInAppointmentRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        AppointmentResponse response = appointmentService.checkInAppointment(
                id,
                request,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/complete")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Bác sĩ hoàn thành buổi khám CHECKED_IN -> COMPLETED sau khi đã lưu hồ sơ bệnh án (FR-APT-03, BR-14)")
    public ResponseEntity<AppointmentResponse> completeAppointment(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CompleteAppointmentRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        AppointmentResponse response = appointmentService.completeAppointment(
                id,
                request,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/no-show")
    @PreAuthorize("hasRole('RECEPTIONIST')")
    @Operation(summary = "Lễ tân đánh dấu bệnh nhân vắng mặt CONFIRMED -> NO_SHOW sau 15 phút kể từ giờ hẹn (FR-APT-03, BR-14, BR-16)")
    public ResponseEntity<AppointmentResponse> markNoShow(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) MarkNoShowRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        AppointmentResponse response = appointmentService.markNoShow(
                id,
                request,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
