package com.clinic.booking.controller;

import com.clinic.booking.dto.emr.AppendAddendumRequest;
import com.clinic.booking.dto.emr.MedicalRecordResponse;
import com.clinic.booking.dto.emr.SaveMedicalRecordRequest;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.MedicalRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/appointments/{appointmentId}/medical-record")
@RequiredArgsConstructor
@Tag(name = "Medical Records (EMR)", description = "Tạo, cập nhật hồ sơ bệnh án, đơn thuốc và ghi chú bổ sung sau 24 giờ (FR-EMR-01, BR-17)")
public class MedicalRecordController {

    private final MedicalRecordService medicalRecordService;

    @GetMapping
    @PreAuthorize("hasAnyRole('DOCTOR', 'PATIENT')")
    @Operation(summary = "Xem chi tiết hồ sơ bệnh án và đơn thuốc của một lịch khám theo phân quyền BR-18 (FR-EMR-02)")
    public ResponseEntity<MedicalRecordResponse> getMedicalRecord(
            @PathVariable Long appointmentId,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        MedicalRecordResponse response = medicalRecordService.getMedicalRecordByAppointmentId(
                appointmentId,
                currentUser.getId(),
                currentUser.getRole(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @PostMapping
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Tạo mới hồ sơ bệnh án và đơn thuốc cho buổi khám CHECKED_IN/COMPLETED (FR-EMR-01, BR-17)")
    public ResponseEntity<MedicalRecordResponse> createMedicalRecord(
            @PathVariable Long appointmentId,
            @Valid @RequestBody SaveMedicalRecordRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        MedicalRecordResponse response = medicalRecordService.createMedicalRecord(
                appointmentId,
                request,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Cập nhật hồ sơ bệnh án và đơn thuốc trong vòng 24 giờ sau hoàn thành (FR-EMR-01, BR-17)")
    public ResponseEntity<MedicalRecordResponse> updateMedicalRecord(
            @PathVariable Long appointmentId,
            @Valid @RequestBody SaveMedicalRecordRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        MedicalRecordResponse response = medicalRecordService.updateMedicalRecord(
                appointmentId,
                request,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/addendum")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Thêm ghi chú bổ sung (Addendum) kèm dấu thời gian sau khi hồ sơ bị khóa 24 giờ (FR-EMR-01 A1, BR-17)")
    public ResponseEntity<MedicalRecordResponse> appendAddendum(
            @PathVariable Long appointmentId,
            @Valid @RequestBody AppendAddendumRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        MedicalRecordResponse response = medicalRecordService.appendAddendum(
                appointmentId,
                request,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
