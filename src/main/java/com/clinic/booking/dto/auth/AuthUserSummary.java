package com.clinic.booking.dto.auth;

import com.clinic.booking.entity.Role;

public record AuthUserSummary(
        Long id,
        String fullName,
        String email,
        Role role
) {
}
