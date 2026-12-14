package com.clinic.booking.dto.admin;

import com.clinic.booking.entity.Role;
import jakarta.validation.constraints.NotNull;

public record UpdateUserRoleRequest(
        @NotNull(message = "Vai trò không được để trống.")
        Role role
) {
}
