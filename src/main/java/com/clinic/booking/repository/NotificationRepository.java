package com.clinic.booking.repository;

import com.clinic.booking.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<Notification> findByAppointmentIdIn(Collection<Long> appointmentIds);

    List<Notification> findByTypeAndAppointmentIdIn(String type, Collection<Long> appointmentIds);
}
