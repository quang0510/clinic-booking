package com.clinic.booking.dto.admin;

import com.clinic.booking.entity.UserStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateUserStatusRequest(
        @NotNull(message = "Trạng thái tài khoản không được để trống.")
        UserStatus status
) {
}
