package com.clinic.booking.dto.doctor;

import com.clinic.booking.entity.TimeSlotStatus;

import java.time.LocalDate;
import java.time.LocalTime;

public record TimeSlotResponse(
        Long id,
        Long scheduleId,
        Long doctorId,
        LocalDate slotDate,
        LocalTime startTime,
        LocalTime endTime,
        Integer maxPatients,
        Integer bookedCount,
        TimeSlotStatus status
) {
}
