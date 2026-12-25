package com.clinic.booking.repository;

import com.clinic.booking.entity.MedicalRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long>, JpaSpecificationExecutor<MedicalRecord> {

    Optional<MedicalRecord> findByAppointmentId(Long appointmentId);

    @EntityGraph(attributePaths = {
            "appointment",
            "patient",
            "doctor", "doctor.user", "doctor.specialty"
    })
    Optional<MedicalRecord> findWithDetailsByAppointmentId(Long appointmentId);

    boolean existsByAppointmentId(Long appointmentId);

    boolean existsByPatientIdAndDoctorId(Long patientId, Long doctorId);

    @Override
    @EntityGraph(attributePaths = {
            "appointment",
            "patient",
            "doctor", "doctor.user", "doctor.specialty"
    })
    Page<MedicalRecord> findAll(@Nullable Specification<MedicalRecord> spec, Pageable pageable);

    @Query("SELECT m.appointment.id FROM MedicalRecord m WHERE m.appointment.id IN :appointmentIds")
    Set<Long> findAppointmentIdsWithMedicalRecord(@Param("appointmentIds") Collection<Long> appointmentIds);

    @Query("""
            SELECT COUNT(m) > 0 FROM MedicalRecord m
            WHERE m.appointment.id = :appointmentId
              AND m.diagnosis IS NOT NULL
              AND TRIM(m.diagnosis) <> ''
            """)
    boolean existsCompletedDiagnosisByAppointmentId(@Param("appointmentId") Long appointmentId);
}
