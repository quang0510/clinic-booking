package com.clinic.booking.repository;

import com.clinic.booking.entity.SystemAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SystemAuditLogRepository extends JpaRepository<SystemAuditLog, Long> {

    List<SystemAuditLog> findByActorUserIdOrderByCreatedAtDesc(Long actorUserId);
}
