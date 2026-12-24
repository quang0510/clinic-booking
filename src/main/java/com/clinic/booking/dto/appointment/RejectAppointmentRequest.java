package com.clinic.booking.dto.appointment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Yêu cầu từ chối lịch khám chờ duyệt (FR-APT-01)")
public record RejectAppointmentRequest(

        @NotBlank(message = "Lý do từ chối không được để trống")
        @Size(min = 5, max = 500, message = "Lý do từ chối phải từ 5 đến 500 ký tự")
        @Schema(
                description = "Lý do từ chối lịch khám (bắt buộc 5–500 ký tự)",
                example = "Chuyên khoa không phù hợp với triệu chứng, đề nghị đặt sang Nội tổng quát"
        )
        String rejectReason
) {
}
