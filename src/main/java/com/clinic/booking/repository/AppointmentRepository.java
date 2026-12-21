package com.clinic.booking.repository;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByAppointmentCode(String appointmentCode);

    long countByAppointmentCodeStartingWith(String prefix);

    long countByPatientIdAndStatusIn(Long patientId, Collection<AppointmentStatus> statuses);

    @Query("""
            SELECT COUNT(a) > 0 FROM Appointment a
            JOIN a.timeSlot ts
            WHERE a.patient.id = :patientId
              AND a.status IN :statuses
              AND ts.slotDate = :slotDate
              AND ts.startTime < :endTime
              AND ts.endTime > :startTime
            """)
    boolean existsPatientTimeOverlap(
            @Param("patientId") Long patientId,
            @Param("statuses") Collection<AppointmentStatus> statuses,
            @Param("slotDate") LocalDate slotDate,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime
    );

    @EntityGraph(attributePaths = {"patient", "patient.user", "doctor", "doctor.user", "timeSlot"})
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.timeSlot.id IN :timeSlotIds
              AND a.status IN :statuses
            ORDER BY a.timeSlot.slotDate ASC, a.timeSlot.startTime ASC, a.id ASC
            """)
    List<Appointment> findByTimeSlotIdsAndStatuses(
            @Param("timeSlotIds") Collection<Long> timeSlotIds,
            @Param("statuses") Collection<AppointmentStatus> statuses
    );

    long countByTimeSlotIdInAndStatusIn(Collection<Long> timeSlotIds, Collection<AppointmentStatus> statuses);
}
