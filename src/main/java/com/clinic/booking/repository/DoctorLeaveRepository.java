package com.clinic.booking.repository;

import com.clinic.booking.entity.DoctorLeave;
import com.clinic.booking.entity.LeaveStatus;
import com.clinic.booking.entity.LeaveType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DoctorLeaveRepository extends JpaRepository<DoctorLeave, Long> {

    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty", "approvedBy"})
    Optional<DoctorLeave> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty", "approvedBy"})
    @Query("""
            SELECT dl FROM DoctorLeave dl
            WHERE (:doctorId IS NULL OR dl.doctor.id = :doctorId)
              AND (:status IS NULL OR dl.status = :status)
              AND (:leaveType IS NULL OR dl.leaveType = :leaveType)
              AND (:fromDateTime IS NULL OR dl.endDateTime >= :fromDateTime)
              AND (:toDateTime IS NULL OR dl.startDateTime <= :toDateTime)
            ORDER BY dl.createdAt DESC, dl.id DESC
            """)
    List<DoctorLeave> searchLeaves(
            @Param("doctorId") Long doctorId,
            @Param("status") LeaveStatus status,
            @Param("leaveType") LeaveType leaveType,
            @Param("fromDateTime") LocalDateTime fromDateTime,
            @Param("toDateTime") LocalDateTime toDateTime
    );

    @Query("""
            SELECT dl FROM DoctorLeave dl
            WHERE dl.doctor.id = :doctorId
              AND dl.status IN :statuses
              AND dl.startDateTime < :endDateTime
              AND dl.endDateTime > :startDateTime
            ORDER BY dl.startDateTime ASC
            """)
    List<DoctorLeave> findOverlappingLeaves(
            @Param("doctorId") Long doctorId,
            @Param("startDateTime") LocalDateTime startDateTime,
            @Param("endDateTime") LocalDateTime endDateTime,
            @Param("statuses") Collection<LeaveStatus> statuses
    );
}
