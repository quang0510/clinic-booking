package com.clinic.booking.dto.doctor;

import com.clinic.booking.entity.DoctorStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateDoctorStatusRequest(
        @NotNull(message = "Trạng thái hồ sơ bác sĩ là bắt buộc.")
        DoctorStatus status
) {
}
