package com.clinic.booking.dto.specialty;

import jakarta.validation.constraints.NotNull;

public record UpdateSpecialtyStatusRequest(
        @NotNull(message = "Trạng thái hoạt động (isActive) là bắt buộc.")
        Boolean isActive
) {
}
