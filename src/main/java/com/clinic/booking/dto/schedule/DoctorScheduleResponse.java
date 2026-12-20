package com.clinic.booking.dto.schedule;

import com.clinic.booking.dto.doctor.TimeSlotResponse;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record DoctorScheduleResponse(
        Long id,
        Long doctorId,
        String doctorName,
        String specialtyName,
        String roomNumber,
        LocalDate workDate,
        LocalTime startTime,
        LocalTime endTime,
        Integer slotDurationMinutes,
        Integer maxPatientsPerSlot,
        int generatedSlotCount,
        int availableSlotCount,
        int bookedSlotCount,
        int blockedSlotCount,
        List<TimeSlotResponse> slots
) {
}
