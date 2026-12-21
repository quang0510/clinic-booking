package com.clinic.booking.dto.appointment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

@Schema(description = "Yêu cầu đặt lịch khám mới (FR-BOK-01)")
public record CreateAppointmentRequest(

        @Schema(description = "ID bệnh nhân (bắt buộc khi Lễ tân đặt hộ; Bệnh nhân tự đặt có thể bỏ trống)")
        Long patientId,

        @NotNull(message = "Bác sĩ không được để trống.")
        @Schema(description = "ID bác sĩ khám", example = "1")
        Long doctorId,

        @NotNull(message = "Khung giờ khám không được để trống.")
        @Schema(description = "ID khung giờ khám (time_slot_id)", example = "10")
        Long timeSlotId,

        @Size(max = 1000, message = "Mô tả triệu chứng / lý do khám không được vượt quá 1000 ký tự.")
        @Schema(description = "Triệu chứng hoặc lý do khám (tùy chọn, tối đa 1000 ký tự)")
        String symptoms,

        @Schema(description = "UUID phiên AI gợi ý chuyên khoa liên kết (nếu có)")
        UUID aiSessionId
) {
}
