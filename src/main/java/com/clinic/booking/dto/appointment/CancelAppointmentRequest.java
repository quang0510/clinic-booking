package com.clinic.booking.dto.appointment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Yêu cầu hủy lịch khám (FR-BOK-03, BR-11)")
public record CancelAppointmentRequest(
        @NotBlank(message = "Lý do hủy lịch không được để trống")
        @Size(min = 5, max = 500, message = "Lý do hủy lịch phải từ 5 đến 500 ký tự")
        @Schema(description = "Lý do hủy lịch khám (5–500 ký tự)", example = "Bận công việc đột xuất, cần dời sang ngày khác")
        String cancelReason
) {
}
