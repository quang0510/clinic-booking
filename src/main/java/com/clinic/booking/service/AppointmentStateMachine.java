package com.clinic.booking.service;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * State Machine tập trung quản lý vòng đời trạng thái lịch khám theo BR-14 (SRS mục 8.6):
 * <ul>
 *     <li>PENDING -> CONFIRMED | REJECTED | CANCELLED</li>
 *     <li>CONFIRMED -> CHECKED_IN | CANCELLED | NO_SHOW</li>
 *     <li>CHECKED_IN -> COMPLETED</li>
 *     <li>REJECTED, CANCELLED, NO_SHOW, COMPLETED là các trạng thái kết thúc (terminal).</li>
 * </ul>
 */
@Component
public class AppointmentStateMachine {

    private static final Map<AppointmentStatus, Set<AppointmentStatus>> ALLOWED_TRANSITIONS;

    static {
        EnumMap<AppointmentStatus, Set<AppointmentStatus>> map = new EnumMap<>(AppointmentStatus.class);
        map.put(AppointmentStatus.PENDING, Collections.unmodifiableSet(EnumSet.of(
                AppointmentStatus.CONFIRMED,
                AppointmentStatus.REJECTED,
                AppointmentStatus.CANCELLED
        )));
        map.put(AppointmentStatus.CONFIRMED, Collections.unmodifiableSet(EnumSet.of(
                AppointmentStatus.CHECKED_IN,
                AppointmentStatus.CANCELLED,
                AppointmentStatus.NO_SHOW
        )));
        map.put(AppointmentStatus.CHECKED_IN, Collections.unmodifiableSet(EnumSet.of(
                AppointmentStatus.COMPLETED
        )));
        map.put(AppointmentStatus.REJECTED, Set.of());
        map.put(AppointmentStatus.CANCELLED, Set.of());
        map.put(AppointmentStatus.NO_SHOW, Set.of());
        map.put(AppointmentStatus.COMPLETED, Set.of());
        ALLOWED_TRANSITIONS = Collections.unmodifiableMap(map);
    }

    public boolean canTransition(AppointmentStatus from, AppointmentStatus to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    public Set<AppointmentStatus> allowedTransitions(AppointmentStatus from) {
        if (from == null) {
            return Set.of();
        }
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of());
    }

    public boolean isTerminal(AppointmentStatus status) {
        return status != null && ALLOWED_TRANSITIONS.getOrDefault(status, Set.of()).isEmpty();
    }

    /**
     * Kiểm tra chuyển trạng thái hợp lệ theo BR-14.
     * Nếu không hợp lệ, ném 400 Bad Request (INVALID_STATUS_TRANSITION).
     */
    public void validateTransition(AppointmentStatus from, AppointmentStatus to) {
        if (!canTransition(from, to)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_STATUS_TRANSITION",
                    "Không thể chuyển trạng thái lịch khám từ " + from + " sang " + to + "."
            );
        }
    }

    /**
     * Kiểm tra chuyển trạng thái theo BR-14 cho các thao tác điều phối đồng thời (FR-APT-01 E1).
     * Nếu trạng thái hiện tại đã thay đổi (ví dụ bệnh nhân vừa tự hủy -> CANCELLED),
     * ném 409 Conflict (APPOINTMENT_STATUS_CONFLICT).
     */
    public void validateTransitionOrConflict(AppointmentStatus from, AppointmentStatus to) {
        if (!canTransition(from, to)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "APPOINTMENT_STATUS_CONFLICT",
                    "Lịch khám đã thay đổi trạng thái thành " + from + ", không thể chuyển sang " + to + "."
            );
        }
    }

    public AppointmentStatus transition(Appointment appointment, AppointmentStatus targetStatus) {
        AppointmentStatus previous = appointment.getStatus();
        validateTransition(previous, targetStatus);
        appointment.setStatus(targetStatus);
        return previous;
    }

    public AppointmentStatus transitionOrConflict(Appointment appointment, AppointmentStatus targetStatus) {
        AppointmentStatus previous = appointment.getStatus();
        validateTransitionOrConflict(previous, targetStatus);
        appointment.setStatus(targetStatus);
        return previous;
    }
}
