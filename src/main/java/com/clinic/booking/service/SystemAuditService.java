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

    private static final int MAX_ACTION_LENGTH = 100;
    private static final int MAX_TARGET_ENTITY_LENGTH = 50;
    private static final int MAX_TARGET_ID_LENGTH = 64;
    private static final int MAX_IP_LENGTH = 45;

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
                .action(truncate(action, MAX_ACTION_LENGTH))
                .targetEntity(truncate(targetEntity, MAX_TARGET_ENTITY_LENGTH))
                .targetId(truncate(targetId, MAX_TARGET_ID_LENGTH))
                .ipAddress(truncate(ipAddress, MAX_IP_LENGTH))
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
