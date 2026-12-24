package com.clinic.booking.dto.appointment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Yêu cầu hoàn thành buổi khám của bác sĩ (FR-APT-03)")
public record CompleteAppointmentRequest(
        @Size(max = 500, message = "Ghi chú hoàn thành buổi khám tối đa 500 ký tự.")
        @Schema(
                description = "Ghi chú kết thúc buổi khám (tùy chọn, tối đa 500 ký tự)",
                example = "Đã hướng dẫn bệnh nhân dùng thuốc và hẹn tái khám sau 2 tuần"
        )
        String note
) {
}
