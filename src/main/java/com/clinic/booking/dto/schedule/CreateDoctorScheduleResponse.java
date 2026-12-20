package com.clinic.booking.dto.schedule;

import java.util.List;

public record CreateDoctorScheduleResponse(
        List<DoctorScheduleResponse> schedules,
        int totalGeneratedSlots
) {
}
