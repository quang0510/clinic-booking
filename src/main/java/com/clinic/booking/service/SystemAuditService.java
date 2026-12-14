package com.clinic.booking.service;

import com.clinic.booking.entity.SystemAuditLog;
import com.clinic.booking.entity.User;
import com.clinic.booking.repository.SystemAuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class SystemAuditService {

    private final SystemAuditLogRepository systemAuditLogRepository;
    private final Clock clinicClock;

    public void record(
            User actorUser,
            String action,
            String targetEntity,
            String targetId,
            String ipAddress,
            String details
    ) {
        SystemAuditLog logEntry = SystemAuditLog.builder()
                .actorUser(actorUser)
                .action(action)
                .targetEntity(targetEntity)
                .targetId(targetId)
                .ipAddress(truncate(ipAddress, 45))
                .details(details)
                .createdAt(LocalDateTime.now(clinicClock))
                .build();
        systemAuditLogRepository.save(logEntry);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
