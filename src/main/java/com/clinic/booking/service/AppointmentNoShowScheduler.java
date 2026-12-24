package com.clinic.booking.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tác vụ định kỳ chạy mỗi 10 phút quét các lịch CONFIRMED quá 30 phút kể từ giờ bắt đầu slot
 * mà chưa check-in để tự động chuyển sang trạng thái NO_SHOW (FR-APT-03 A2, BR-16).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentNoShowScheduler {

    private final AppointmentService appointmentService;

    @Value("${app.scheduler.no-show-enabled:true}")
    private boolean enabled;

    @Scheduled(
            initialDelayString = "${app.scheduler.no-show-initial-delay-ms:60000}",
            fixedDelayString = "${app.scheduler.no-show-fixed-delay-ms:600000}"
    )
    public void processOverdueNoShows() {
        if (!enabled) {
            return;
        }
        int markedCount = appointmentService.autoMarkNoShowAppointments();
        if (markedCount > 0) {
            log.info("Auto-marked {} overdue CONFIRMED appointments as NO_SHOW (BR-16)", markedCount);
        }
    }
}
