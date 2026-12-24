package com.clinic.booking.dto.appointment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Yêu cầu đánh dấu bệnh nhân vắng mặt NO_SHOW (FR-APT-03, BR-16)")
public record MarkNoShowRequest(
        @Size(max = 500, message = "Ghi chú đánh dấu vắng mặt tối đa 500 ký tự.")
        @Schema(
                description = "Ghi chú lý do/tình huống đánh dấu vắng mặt (tùy chọn, tối đa 500 ký tự)",
                example = "Đã gọi điện 2 lần sau 15 phút nhưng bệnh nhân không nghe máy"
        )
        String note
) {
}
