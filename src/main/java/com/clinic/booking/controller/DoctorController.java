package com.clinic.booking.controller;

import com.clinic.booking.dto.doctor.DoctorSummaryResponse;
import com.clinic.booking.dto.doctor.TimeSlotResponse;
import com.clinic.booking.entity.Role;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.DoctorDirectoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/doctors")
@RequiredArgsConstructor
@Tag(name = "Doctor Directory", description = "Tìm kiếm, lọc bác sĩ đang hoạt động và xem khung giờ trống theo ngày (FR-DOC-03)")
public class DoctorController {

    private final DoctorDirectoryService doctorDirectoryService;

    @GetMapping
    @Operation(summary = "Tìm kiếm và lọc danh sách bác sĩ đang hoạt động theo chuyên khoa, từ khóa, ngày có lịch trống (Public - FR-DOC-03)")
    public ResponseEntity<List<DoctorSummaryResponse>> searchDoctors(
            @RequestParam(required = false) Long specialtyId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        DoctorDirectoryService.DoctorSearchResult result = doctorDirectoryService.searchActiveDoctors(
                specialtyId,
                keyword,
                date,
                page,
                size,
                isWalkInEligible(currentUser)
        );
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.totalCount()))
                .body(result.items());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết hồ sơ bác sĩ đang hoạt động kèm tổng khung giờ trống trong 30 ngày tới (Public - FR-DOC-03)")
    public ResponseEntity<DoctorSummaryResponse> getDoctorById(
            @PathVariable Long id,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        return ResponseEntity.ok(doctorDirectoryService.getActiveDoctorById(id, isWalkInEligible(currentUser)));
    }

    @GetMapping("/{id}/slots")
    @Operation(summary = "Xem danh sách khung giờ còn trống theo ngày của bác sĩ thỏa BR-08 (Public - FR-DOC-03)")
    public ResponseEntity<List<TimeSlotResponse>> getDoctorAvailableSlots(
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal ClinicUserDetails currentUser
    ) {
        return ResponseEntity.ok(
                doctorDirectoryService.getAvailableSlots(id, date, isWalkInEligible(currentUser))
        );
    }

    private boolean isWalkInEligible(ClinicUserDetails currentUser) {
        if (currentUser == null) {
            return false;
        }
        Role role = currentUser.getRole();
        return role == Role.RECEPTIONIST || role == Role.ADMIN;
    }
}
