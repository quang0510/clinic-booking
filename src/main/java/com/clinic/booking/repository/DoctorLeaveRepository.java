package com.clinic.booking.repository;

import com.clinic.booking.entity.DoctorLeave;
import com.clinic.booking.entity.LeaveStatus;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DoctorLeaveRepository extends JpaRepository<DoctorLeave, Long>, JpaSpecificationExecutor<DoctorLeave> {

    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty", "approvedBy"})
    Optional<DoctorLeave> findWithDetailsById(Long id);

    @Override
    @EntityGraph(attributePaths = {"doctor", "doctor.user", "doctor.specialty", "approvedBy"})
    List<DoctorLeave> findAll(@Nullable Specification<DoctorLeave> spec, Sort sort);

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
