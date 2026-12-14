package com.clinic.booking.dto.auth;

import com.clinic.booking.entity.Role;

public record RegisterResponse(
        Long userId,
        Long patientId,
        String patientCode,
        String fullName,
        String email,
        Role role,
        String message
) {
}
