package com.clinic.booking.controller;

import com.clinic.booking.dto.patient.PatientProfileResponse;
import com.clinic.booking.dto.patient.UpdatePatientProfileRequest;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.PatientProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/patients/me")
@PreAuthorize("hasRole('PATIENT')")
@RequiredArgsConstructor
@Tag(name = "Patient Profile", description = "Xem và cập nhật hồ sơ cá nhân bệnh nhân (FR-PAT-01)")
public class PatientProfileController {

    private final PatientProfileService patientProfileService;

    @GetMapping
    @Operation(summary = "Xem hồ sơ cá nhân của bệnh nhân đang đăng nhập (FR-PAT-01)")
    public ResponseEntity<PatientProfileResponse> getMyProfile(
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        return ResponseEntity.ok(patientProfileService.getMyProfile(currentUser.getId()));
    }

    @PutMapping
    @Operation(summary = "Cập nhật hồ sơ cá nhân & thông tin y tế nền của bệnh nhân (FR-PAT-01)")
    public ResponseEntity<PatientProfileResponse> updateMyProfile(
            @Valid @RequestBody UpdatePatientProfileRequest request,
            @AuthenticationPrincipal ClinicUserDetails currentUser,
            HttpServletRequest httpRequest
    ) {
        PatientProfileResponse updated = patientProfileService.updateMyProfile(
                currentUser.getId(),
                request,
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(updated);
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
