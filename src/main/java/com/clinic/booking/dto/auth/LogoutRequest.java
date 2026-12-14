package com.clinic.booking.dto.auth;

public record LogoutRequest(
        String refreshToken
) {
}
