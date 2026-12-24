package com.clinic.booking.controller;

import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.emr.MedicalRecordResponse;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.MedicalRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
@Tag(name = "Medical Records (EMR)", description = "Tra cứu lịch sử hồ sơ bệnh án và đơn thuốc theo phân quyền BR-18 (FR-EMR-02)")
public class PatientMedicalRecordController {

    private final MedicalRecordService medicalRecordService;

    @GetMapping("/me/medical-records")
    @PreAuthorize("hasRole('PATIENT')")
    @Operation(summary = "Bệnh nhân xem lịch sử hồ sơ bệnh án & đơn thuốc của chính mình (FR-EMR-02, BR-18)")
    public ResponseEntity<PageResponse<MedicalRecordResponse>> getMyMedicalRecords(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        PageResponse<MedicalRecordResponse> response = medicalRecordService.getMyMedicalRecords(
                fromDate,
                toDate,
                page,
                size,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{patientId}/medical-records")
    @PreAuthorize("hasAnyRole('DOCTOR', 'PATIENT')")
    @Operation(summary = "Xem lịch sử hồ sơ bệnh án của bệnh nhân (chỉ Bác sĩ có lịch khám với bệnh nhân hoặc chính Bệnh nhân đó - FR-EMR-02, BR-18)")
    public ResponseEntity<PageResponse<MedicalRecordResponse>> getPatientMedicalRecords(
            @PathVariable Long patientId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        PageResponse<MedicalRecordResponse> response = medicalRecordService.getPatientMedicalRecords(
                patientId,
                fromDate,
                toDate,
                page,
                size,
                currentUser.getId(),
                currentUser.getRole(),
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
