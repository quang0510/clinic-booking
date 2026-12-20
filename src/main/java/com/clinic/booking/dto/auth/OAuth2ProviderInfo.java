package com.clinic.booking.dto.auth;

public record OAuth2ProviderInfo(
        String id,
        String name,
        boolean configured,
        String authorizationUrl
) {
}
