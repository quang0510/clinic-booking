package com.clinic.booking.dto.appointment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Yêu cầu đổi lịch khám sang khung giờ mới (FR-BOK-04, BR-12)")
public record RescheduleAppointmentRequest(
        @NotNull(message = "Khung giờ mới (newTimeSlotId) không được để trống")
        @Schema(description = "ID khung giờ khám mới còn trống", example = "120")
        Long newTimeSlotId,

        @Size(max = 500, message = "Lý do đổi lịch tối đa 500 ký tự")
        @Schema(description = "Lý do đổi lịch (tùy chọn, tối đa 500 ký tự)", example = "Đổi sang khung giờ chiều do bận việc buổi sáng")
        String reason
) {
}
