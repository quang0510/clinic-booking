package com.clinic.booking.repository;

import com.clinic.booking.entity.DoctorSchedule;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface DoctorScheduleRepository extends JpaRepository<DoctorSchedule, Long> {

    List<DoctorSchedule> findByDoctorIdAndWorkDateOrderByStartTimeAsc(Long doctorId, LocalDate workDate);

    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty"})
    Optional<DoctorSchedule> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty"})
    @Query("""
            SELECT ds FROM DoctorSchedule ds
            WHERE (:doctorId IS NULL OR ds.doctor.id = :doctorId)
              AND (:workDate IS NULL OR ds.workDate = :workDate)
              AND (:fromDate IS NULL OR ds.workDate >= :fromDate)
              AND (:toDate IS NULL OR ds.workDate <= :toDate)
            ORDER BY ds.workDate ASC, ds.startTime ASC
            """)
    List<DoctorSchedule> searchSchedules(
            @Param("doctorId") Long doctorId,
            @Param("workDate") LocalDate workDate,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate
    );

    @Query("""
            SELECT ds FROM DoctorSchedule ds
            WHERE ds.doctor.id = :doctorId
              AND ds.workDate = :workDate
              AND ds.startTime < :endTime
              AND ds.endTime > :startTime
            ORDER BY ds.startTime ASC
            """)
    List<DoctorSchedule> findOverlappingSchedules(
            @Param("doctorId") Long doctorId,
            @Param("workDate") LocalDate workDate,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime
    );

    @Query(value = """
            SELECT COUNT(*)
            FROM doctor_leaves dl
            WHERE dl.doctor_id = :doctorId
              AND dl.status = 'APPROVED'
              AND dl.start_datetime < :windowEnd
              AND dl.end_datetime > :windowStart
            """, nativeQuery = true)
    long countOverlappingApprovedLeaves(
            @Param("doctorId") Long doctorId,
            @Param("windowStart") LocalDateTime windowStart,
            @Param("windowEnd") LocalDateTime windowEnd
    );
}
