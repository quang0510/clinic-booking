package com.clinic.booking.controller;

import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.admin.AdminUserResponse;
import com.clinic.booking.dto.admin.CreateStaffUserRequest;
import com.clinic.booking.dto.admin.UpdateUserRoleRequest;
import com.clinic.booking.dto.admin.UpdateUserStatusRequest;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.service.AdminUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin User Management", description = "Quản lý tài khoản nhân sự & phân quyền RBAC (FR-AUTH-04)")
public class AdminUserController {

    private final AdminUserService adminUserService;

    @GetMapping
    @Operation(summary = "Danh sách và tìm kiếm/lọc tài khoản theo vai trò, trạng thái, từ khóa (FR-AUTH-04 A1)")
    public ResponseEntity<PageResponse<AdminUserResponse>> listUsers(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        return ResponseEntity.ok(adminUserService.listUsers(role, status, keyword, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết một tài khoản")
    public ResponseEntity<AdminUserResponse> getUserById(@PathVariable Long id) {
        return ResponseEntity.ok(adminUserService.getUserById(id));
    }

    @PostMapping
    @Operation(summary = "Tạo tài khoản nhân sự mới (DOCTOR / RECEPTIONIST / ADMIN) (FR-AUTH-04)")
    public ResponseEntity<AdminUserResponse> createStaffUser(
            @Valid @RequestBody CreateStaffUserRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminUserResponse created = adminUserService.createStaffUser(
                request,
                adminUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Khóa (INACTIVE) hoặc mở khóa (ACTIVE) tài khoản (FR-AUTH-04)")
    public ResponseEntity<AdminUserResponse> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminUserResponse updated = adminUserService.updateUserStatus(
                id,
                request,
                adminUser.getId(),
                extractClientIp(httpRequest)
        );
        return ResponseEntity.ok(updated);
    }

    @PatchMapping("/{id}/role")
    @Operation(summary = "Cập nhật vai trò cho tài khoản nhân sự (FR-AUTH-04)")
    public ResponseEntity<AdminUserResponse> updateUserRole(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRoleRequest request,
            @AuthenticationPrincipal ClinicUserDetails adminUser,
            HttpServletRequest httpRequest
    ) {
        AdminUserResponse updated = adminUserService.updateUserRole(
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
