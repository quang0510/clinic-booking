package com.clinic.booking.repository;

import com.clinic.booking.entity.TimeSlot;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TimeSlotRepository extends JpaRepository<TimeSlot, Long> {

    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty"})
    Optional<TimeSlot> findWithDoctorDetailsById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT ts FROM TimeSlot ts
            JOIN FETCH ts.doctor d
            JOIN FETCH d.user
            JOIN FETCH d.specialty
            LEFT JOIN FETCH ts.schedule
            WHERE ts.id = :id
            """)
    Optional<TimeSlot> findByIdForUpdate(@Param("id") Long id);

    List<TimeSlot> findByScheduleIdOrderByStartTimeAsc(Long scheduleId);

    List<TimeSlot> findByScheduleIdInOrderBySlotDateAscStartTimeAsc(Collection<Long> scheduleIds);

    Optional<TimeSlot> findByIdAndScheduleId(Long id, Long scheduleId);

    List<TimeSlot> findByDoctorIdAndSlotDateBetweenOrderBySlotDateAscStartTimeAsc(
            Long doctorId,
            LocalDate startDate,
            LocalDate endDate
    );

    @Query("""
            SELECT ts FROM TimeSlot ts
            WHERE ts.doctor.id = :doctorId
              AND ts.slotDate = :slotDate
              AND ts.status = com.clinic.booking.entity.TimeSlotStatus.AVAILABLE
              AND ts.bookedCount < ts.maxPatients
            ORDER BY ts.startTime ASC
            """)
    List<TimeSlot> findAvailableByDoctorIdAndSlotDate(
            @Param("doctorId") Long doctorId,
            @Param("slotDate") LocalDate slotDate
    );

    @Query("""
            SELECT ts FROM TimeSlot ts
            WHERE ts.doctor.id = :doctorId
              AND ts.slotDate BETWEEN :startDate AND :endDate
              AND ts.status = com.clinic.booking.entity.TimeSlotStatus.AVAILABLE
              AND ts.bookedCount < ts.maxPatients
            ORDER BY ts.slotDate ASC, ts.startTime ASC
            """)
    List<TimeSlot> findAvailableByDoctorIdAndSlotDateBetween(
            @Param("doctorId") Long doctorId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );

    @Query("""
            SELECT ts FROM TimeSlot ts
            WHERE ts.doctor.id IN :doctorIds
              AND ts.slotDate BETWEEN :startDate AND :endDate
              AND ts.status = com.clinic.booking.entity.TimeSlotStatus.AVAILABLE
              AND ts.bookedCount < ts.maxPatients
            ORDER BY ts.doctor.id ASC, ts.slotDate ASC, ts.startTime ASC
            """)
    List<TimeSlot> findAvailableByDoctorIdsAndSlotDateBetween(
            @Param("doctorIds") Collection<Long> doctorIds,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
}
