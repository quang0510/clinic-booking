package com.clinic.booking.entity;

import java.util.Locale;

public enum AuthProvider {
    LOCAL,
    GOOGLE,
    FACEBOOK;

    public static AuthProvider fromRegistrationId(String registrationId) {
        if (registrationId == null || registrationId.isBlank()) {
            return LOCAL;
        }
        return switch (registrationId.trim().toLowerCase(Locale.ROOT)) {
            case "google" -> GOOGLE;
            case "facebook" -> FACEBOOK;
            default -> throw new IllegalArgumentException("Nhà cung cấp OAuth2 không được hỗ trợ: " + registrationId);
        };
    }
}
