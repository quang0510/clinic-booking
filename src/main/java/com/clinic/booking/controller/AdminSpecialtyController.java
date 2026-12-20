package com.clinic.booking.controller;

import com.clinic.booking.dto.specialty.AdminSpecialtyResponse;
import com.clinic.booking.service.SpecialtyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/specialties")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin Specialty Management", description = "Tra cứu danh mục chuyên khoa đầy đủ kèm số bác sĩ & lịch sắp tới cho Quản trị viên (FR-DOC-01)")
public class AdminSpecialtyController {

    private final SpecialtyService specialtyService;

    @GetMapping
    @Operation(summary = "Danh sách và tìm kiếm/lọc toàn bộ chuyên khoa gồm cả ACTIVE và INACTIVE (FR-DOC-01 A1)")
    public ResponseEntity<List<AdminSpecialtyResponse>> listAdminSpecialties(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean isActive
    ) {
        return ResponseEntity.ok(specialtyService.searchAdminSpecialties(keyword, isActive));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết chuyên khoa cho Quản trị viên")
    public ResponseEntity<AdminSpecialtyResponse> getAdminSpecialtyById(@PathVariable Long id) {
        return ResponseEntity.ok(specialtyService.getAdminSpecialtyById(id));
    }
}
