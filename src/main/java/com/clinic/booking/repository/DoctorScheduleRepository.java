package com.clinic.booking.repository;

import com.clinic.booking.entity.DoctorSchedule;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface DoctorScheduleRepository extends JpaRepository<DoctorSchedule, Long>, JpaSpecificationExecutor<DoctorSchedule> {

    List<DoctorSchedule> findByDoctorIdAndWorkDateOrderByStartTimeAsc(Long doctorId, LocalDate workDate);

    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty"})
    Optional<DoctorSchedule> findWithDetailsById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ds FROM DoctorSchedule ds WHERE ds.id = :id")
    Optional<DoctorSchedule> findByIdForUpdate(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty"})
    List<DoctorSchedule> findAll(@Nullable Specification<DoctorSchedule> spec, Sort sort);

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
