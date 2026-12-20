package com.clinic.booking.dto;

public record SpecialtyResponse(
        Long id,
        String code,
        String name,
        String description,
        Boolean isActive,
        long doctorCount
) {
}
