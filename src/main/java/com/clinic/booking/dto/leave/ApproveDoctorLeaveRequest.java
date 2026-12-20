package com.clinic.booking.dto.leave;

public record ApproveDoctorLeaveRequest(
        AffectedAppointmentAction affectedAppointmentAction
) {
}
