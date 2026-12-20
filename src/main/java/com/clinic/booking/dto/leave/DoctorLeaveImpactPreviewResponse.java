package com.clinic.booking.dto.leave;

import java.time.LocalDateTime;
import java.util.List;

public record DoctorLeaveImpactPreviewResponse(
        Long doctorId,
        String doctorName,
        LocalDateTime startDateTime,
        LocalDateTime endDateTime,
        int overlappingSlotCount,
        int affectedAppointmentCount,
        List<Long> affectedAppointmentIds,
        List<String> affectedAppointmentCodes,
        boolean hasCheckedInAppointments,
        List<String> checkedInAppointmentCodes
) {
}
