package com.clinic.booking.dto.specialty;

import java.time.LocalDateTime;

public record AdminSpecialtyResponse(
        Long id,
        String code,
        String name,
        String description,
        Boolean isActive,
        long doctorCount,
        long upcomingAppointmentCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
