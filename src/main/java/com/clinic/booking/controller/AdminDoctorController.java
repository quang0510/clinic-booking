package com.clinic.booking.controller;

import com.clinic.booking.dto.doctor.AdminDoctorResponse;
import com.clinic.booking.dto.doctor.SaveDoctorProfileRequest;
import com.clinic.booking.dto.doctor.UpdateDoctorStatusRequest;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.DoctorManagementService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/doctors")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin Doctor Management", description = "Quản lý hồ sơ chuyên môn bác sĩ (FR-DOC-02)")
public class AdminDoctorController {

    private final DoctorManagementService doctorManagementService;

    @GetMapping
    @Operation(summary = "Danh sách và tìm kiếm/lọc toàn bộ hồ sơ bác sĩ (FR-DOC-02)")
    public ResponseEntity<List<AdminDoctorResponse>> listDoctors(
            @RequestParam(required = false) Long specialtyId,
            @RequestParam(required = false) DoctorStatus status,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(doctorManagementService.searchDoctors(specialtyId, status, keyword));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết hồ sơ bác sĩ")
    public ResponseEntity<AdminDoctorResponse> getDoctorById(@PathVariable Long id) {
        return ResponseEntity.ok(doctorManagementService.getDoctorById(id));
    }

    @PostMapping
    @Operation(summary = "Tạo hồ sơ chuyên môn bác sĩ mới (FR-DOC-02)")
    public ResponseEntity<AdminDoctorResponse> createDoctor(
            @Valid @RequestBody SaveDoctorProfileRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminDoctorResponse created = doctorManagementService.createDoctor(
                request,
                adminUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Cập nhật hồ sơ chuyên môn bác sĩ (FR-DOC-02 A1)")
    public ResponseEntity<AdminDoctorResponse> updateDoctor(
            @PathVariable Long id,
            @Valid @RequestBody SaveDoctorProfileRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminDoctorResponse updated = doctorManagementService.updateDoctor(
                id,
                request,
                adminUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(updated);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Cập nhật trạng thái hoạt động của bác sĩ ACTIVE/INACTIVE (FR-DOC-02 A1)")
    public ResponseEntity<AdminDoctorResponse> updateDoctorStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDoctorStatusRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminDoctorResponse updated = doctorManagementService.updateDoctorStatus(
                id,
                request,
                adminUser.getId(),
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
