package com.clinic.booking.dto.leave;

import com.clinic.booking.entity.LeaveStatus;
import com.clinic.booking.entity.LeaveType;

import java.time.LocalDateTime;
import java.util.List;

public record DoctorLeaveResponse(
        Long id,
        Long doctorId,
        String doctorName,
        String specialtyName,
        LeaveType leaveType,
        LocalDateTime startDateTime,
        LocalDateTime endDateTime,
        String reason,
        LeaveStatus status,
        int affectedAppointmentCount,
        List<Long> affectedAppointmentIds,
        List<String> affectedAppointmentCodes,
        int blockedSlotCount,
        Long approvedById,
        String approvedByName,
        LocalDateTime createdAt
) {
}
