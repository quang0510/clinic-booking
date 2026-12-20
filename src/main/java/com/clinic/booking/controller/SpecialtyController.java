package com.clinic.booking.controller;

import com.clinic.booking.dto.SpecialtyResponse;
import com.clinic.booking.dto.specialty.AdminSpecialtyResponse;
import com.clinic.booking.dto.specialty.SaveSpecialtyRequest;
import com.clinic.booking.dto.specialty.UpdateSpecialtyStatusRequest;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.SpecialtyService;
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

import java.util.List;

@RestController
@RequestMapping("/api/v1/specialties")
@RequiredArgsConstructor
@Tag(name = "Specialty Management", description = "Danh mục chuyên khoa công khai và CRUD chuyên khoa cho Quản trị viên (FR-DOC-01)")
public class SpecialtyController {

    private final SpecialtyService specialtyService;

    @GetMapping
    @Operation(summary = "Danh sách các chuyên khoa đang hoạt động (Public)")
    public ResponseEntity<List<SpecialtyResponse>> listActiveSpecialties() {
        return ResponseEntity.ok(specialtyService.getActiveSpecialties());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết một chuyên khoa (Public)")
    public ResponseEntity<SpecialtyResponse> getSpecialtyById(@PathVariable Long id) {
        return ResponseEntity.ok(specialtyService.getPublicSpecialtyById(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Tạo mới chuyên khoa (ADMIN - FR-DOC-01)")
    public ResponseEntity<AdminSpecialtyResponse> createSpecialty(
            @Valid @RequestBody SaveSpecialtyRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminSpecialtyResponse created = specialtyService.createSpecialty(
                request,
                adminUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cập nhật thông tin chuyên khoa (ADMIN - FR-DOC-01)")
    public ResponseEntity<AdminSpecialtyResponse> updateSpecialty(
            @PathVariable Long id,
            @Valid @RequestBody SaveSpecialtyRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminSpecialtyResponse updated = specialtyService.updateSpecialty(
                id,
                request,
                adminUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(updated);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Bật/tắt trạng thái hoạt động chuyên khoa, chặn tắt nếu còn lịch tương lai BR-06 (ADMIN - FR-DOC-01)")
    public ResponseEntity<AdminSpecialtyResponse> updateSpecialtyStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateSpecialtyStatusRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminSpecialtyResponse updated = specialtyService.updateSpecialtyStatus(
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
