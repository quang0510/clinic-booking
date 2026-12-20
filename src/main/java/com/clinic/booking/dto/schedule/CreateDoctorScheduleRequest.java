package com.clinic.booking.dto.schedule;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record CreateDoctorScheduleRequest(
        @NotNull(message = "Vui lòng chọn bác sĩ.")
        Long doctorId,

        ScheduleCreationMode mode,

        @NotNull(message = "Vui lòng chọn ngày làm việc.")
        LocalDate workDate,

        LocalDate toDate,

        List<Integer> daysOfWeek,

        @NotNull(message = "Vui lòng chọn giờ bắt đầu ca.")
        LocalTime startTime,

        @NotNull(message = "Vui lòng chọn giờ kết thúc ca.")
        LocalTime endTime,

        @NotNull(message = "Vui lòng chọn thời lượng mỗi khung giờ.")
        Integer slotDurationMinutes,

        @NotNull(message = "Vui lòng nhập số bệnh nhân tối đa mỗi khung giờ.")
        @Min(value = 1, message = "Số bệnh nhân tối đa mỗi khung giờ phải từ 1 đến 3 (BR-07).")
        @Max(value = 3, message = "Số bệnh nhân tối đa mỗi khung giờ phải từ 1 đến 3 (BR-07).")
        Integer maxPatientsPerSlot
) {
}
