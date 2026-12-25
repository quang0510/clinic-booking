package com.clinic.booking.repository;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long>, JpaSpecificationExecutor<Appointment> {

    @EntityGraph(attributePaths = {
            "patient", "patient.user",
            "doctor", "doctor.user", "doctor.specialty",
            "timeSlot", "timeSlot.schedule",
            "confirmedBy", "cancelledBy"
    })
    Optional<Appointment> findWithDetailsById(Long id);

    @Override
    @EntityGraph(attributePaths = {
            "patient", "patient.user",
            "doctor", "doctor.user", "doctor.specialty",
            "timeSlot",
            "confirmedBy", "cancelledBy"
    })
    Page<Appointment> findAll(@Nullable Specification<Appointment> spec, Pageable pageable);

    boolean existsByAppointmentCode(String appointmentCode);

    boolean existsByPatientIdAndDoctorId(Long patientId, Long doctorId);

    boolean existsByPatientIdAndDoctorIdAndStatusIn(
            Long patientId,
            Long doctorId,
            Collection<AppointmentStatus> statuses
    );

    long countByAppointmentCodeStartingWith(String prefix);

    @Query(value = "SELECT nextval('seq_appointment_code')", nativeQuery = true)
    Long nextAppointmentCodeSequence();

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

    @Query("""
            SELECT COUNT(a) > 0 FROM Appointment a
            JOIN a.timeSlot ts
            WHERE a.patient.id = :patientId
              AND a.id <> :excludeAppointmentId
              AND a.status IN :statuses
              AND ts.slotDate = :slotDate
              AND ts.startTime < :endTime
              AND ts.endTime > :startTime
            """)
    boolean existsPatientTimeOverlapExcludingAppointment(
            @Param("patientId") Long patientId,
            @Param("excludeAppointmentId") Long excludeAppointmentId,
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

    @Query("""
            SELECT COALESCE(MAX(a.queueNumber), 0) FROM Appointment a
            WHERE a.doctor.id = :doctorId
              AND a.timeSlot.schedule.id = :scheduleId
              AND a.timeSlot.slotDate = :slotDate
            """)
    Integer findMaxQueueNumberByDoctorAndScheduleAndDate(
            @Param("doctorId") Long doctorId,
            @Param("scheduleId") Long scheduleId,
            @Param("slotDate") LocalDate slotDate
    );

    @Query("""
            SELECT COALESCE(MAX(a.queueNumber), 0) FROM Appointment a
            WHERE a.doctor.id = :doctorId
              AND a.timeSlot.slotDate = :slotDate
            """)
    Integer findMaxQueueNumberByDoctorAndDate(
            @Param("doctorId") Long doctorId,
            @Param("slotDate") LocalDate slotDate
    );

    @EntityGraph(attributePaths = {
            "patient", "patient.user",
            "doctor", "doctor.user", "doctor.specialty",
            "timeSlot"
    })
    @Query("""
            SELECT a FROM Appointment a
            JOIN a.timeSlot ts
            WHERE a.status = :status
              AND (a.requiresReschedule IS NULL OR a.requiresReschedule = false)
              AND ts.status <> com.clinic.booking.entity.TimeSlotStatus.BLOCKED
              AND (
                    ts.slotDate < :cutoffDate
                    OR (ts.slotDate = :cutoffDate AND ts.startTime < :cutoffTime)
              )
            ORDER BY ts.slotDate ASC, ts.startTime ASC, a.id ASC
            """)
    List<Appointment> findOverdueAppointmentsForAutoNoShow(
            @Param("status") AppointmentStatus status,
            @Param("cutoffDate") LocalDate cutoffDate,
            @Param("cutoffTime") LocalTime cutoffTime
    );
}
