package com.clinic.booking.dto.leave;

import com.clinic.booking.entity.LeaveType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record CreateDoctorLeaveRequest(
        Long doctorId,
        @NotNull(message = "Loại lịch nghỉ là bắt buộc")
        LeaveType leaveType,
        @NotNull(message = "Thời điểm bắt đầu nghỉ là bắt buộc")
        LocalDateTime startDateTime,
        @NotNull(message = "Thời điểm kết thúc nghỉ là bắt buộc")
        LocalDateTime endDateTime,
        @NotBlank(message = "Lý do nghỉ không được để trống")
        @Size(min = 5, max = 500, message = "Lý do nghỉ phải từ 5 đến 500 ký tự")
        String reason,
        AffectedAppointmentAction affectedAppointmentAction
) {
}
