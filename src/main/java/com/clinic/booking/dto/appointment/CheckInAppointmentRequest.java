package com.clinic.booking.dto.appointment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Yêu cầu Check-in bệnh nhân tại quầy lễ tân (FR-APT-02, BR-15)")
public record CheckInAppointmentRequest(
        @Schema(
                description = "Xác nhận check-in trễ (16–30 phút sau giờ bắt đầu khung giờ khám) nếu bác sĩ đồng ý (FR-APT-02 A1)",
                example = "false"
        )
        Boolean lateOverride,

        @Size(max = 255, message = "Ghi chú check-in tối đa 255 ký tự.")
        @Schema(
                description = "Ghi chú thêm khi check-in (tùy chọn, tối đa 255 ký tự)",
                example = "Bệnh nhân đến trễ 20 phút do kẹt xe, bác sĩ đã đồng ý tiếp nhận"
        )
        String note
) {
}
