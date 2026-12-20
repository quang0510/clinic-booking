package com.clinic.booking.dto.schedule;

import com.clinic.booking.entity.TimeSlotStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateTimeSlotStatusRequest(
        @NotNull(message = "Vui lòng chọn trạng thái khung giờ (AVAILABLE hoặc BLOCKED).")
        TimeSlotStatus status
) {
}
