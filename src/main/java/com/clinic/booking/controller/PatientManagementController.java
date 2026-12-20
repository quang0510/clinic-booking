package com.clinic.booking.controller;

import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.auth.MessageResponse;
import com.clinic.booking.dto.patient.CreateWalkInPatientRequest;
import com.clinic.booking.dto.patient.PatientSummaryResponse;
import com.clinic.booking.dto.patient.UpdateAdminPatientRequest;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.PatientManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
@Tag(name = "Patient Management", description = "Tra cứu danh sách bệnh nhân, tạo hồ sơ khách walk-in & bảo vệ dữ liệu BR-05 (FR-PAT-02)")
public class PatientManagementController {

    private final PatientManagementService patientManagementService;

    @GetMapping
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'DOCTOR', 'ADMIN')")
    @Operation(summary = "Tìm kiếm & phân trang danh sách bệnh nhân theo mã, họ tên, SĐT, email (FR-PAT-02)")
    public ResponseEntity<PageResponse<PatientSummaryResponse>> searchPatients(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(patientManagementService.searchPatients(keyword, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'DOCTOR', 'ADMIN')")
    @Operation(summary = "Xem thông tin hành chính của một bệnh nhân theo ID (FR-PAT-02, BR-18)")
    public ResponseEntity<PatientSummaryResponse> getPatientById(@PathVariable Long id) {
        return ResponseEntity.ok(patientManagementService.getPatientById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    @Operation(summary = "Tạo mới hồ sơ bệnh nhân walk-in / đặt qua điện thoại (FR-PAT-02)")
    public ResponseEntity<PatientSummaryResponse> createWalkInPatient(
            @Valid @RequestBody CreateWalkInPatientRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        PatientSummaryResponse created = patientManagementService.createWalkInPatient(
                request,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    @Operation(summary = "Cập nhật thông tin hành chính của bệnh nhân tại quầy (FR-PAT-02 A1)")
    public ResponseEntity<PatientSummaryResponse> updatePatientAdminInfo(
            @PathVariable Long id,
            @Valid @RequestBody UpdateAdminPatientRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        PatientSummaryResponse updated = patientManagementService.updatePatientAdminInfo(
                id,
                request,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(updated);
    }

    @PatchMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin vô hiệu hóa tài khoản bệnh nhân (soft deactivate theo BR-05, FR-PAT-02 A2)")
    public ResponseEntity<PatientSummaryResponse> deactivatePatientAccount(
            @PathVariable Long id,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        PatientSummaryResponse updated = patientManagementService.deactivatePatientAccount(
                id,
                currentUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin xóa hồ sơ bệnh nhân (chặn xóa cứng 409 nếu đã có lịch khám hoặc bệnh án theo BR-05)")
    public ResponseEntity<MessageResponse> deletePatient(
            @PathVariable Long id,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        patientManagementService.deletePatient(id, currentUser.getId(), extractClientIp(httpRequest));
        return ResponseEntity.ok(new MessageResponse("Đã xóa hồ sơ bệnh nhân thành công."));
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
