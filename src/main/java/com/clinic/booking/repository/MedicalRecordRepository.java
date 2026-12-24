package com.clinic.booking.repository;

import com.clinic.booking.entity.MedicalRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    Optional<MedicalRecord> findByAppointmentId(Long appointmentId);

    @EntityGraph(attributePaths = {
            "appointment",
            "patient",
            "doctor", "doctor.user", "doctor.specialty"
    })
    Optional<MedicalRecord> findWithDetailsByAppointmentId(Long appointmentId);

    boolean existsByAppointmentId(Long appointmentId);

    boolean existsByPatientIdAndDoctorId(Long patientId, Long doctorId);

    @EntityGraph(attributePaths = {
            "appointment",
            "patient",
            "doctor", "doctor.user", "doctor.specialty"
    })
    @Query(
            value = """
                    SELECT m FROM MedicalRecord m
                    WHERE m.patient.id = :patientId
                      AND (:fromDate IS NULL OR m.visitDate >= :fromDate)
                      AND (:toDate IS NULL OR m.visitDate <= :toDate)
                    ORDER BY m.visitDate DESC, m.id DESC
                    """,
            countQuery = """
                    SELECT COUNT(m) FROM MedicalRecord m
                    WHERE m.patient.id = :patientId
                      AND (:fromDate IS NULL OR m.visitDate >= :fromDate)
                      AND (:toDate IS NULL OR m.visitDate <= :toDate)
                    """
    )
    Page<MedicalRecord> findPatientMedicalHistory(
            @Param("patientId") Long patientId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable
    );

    @Query("""
            SELECT COUNT(m) > 0 FROM MedicalRecord m
            WHERE m.appointment.id = :appointmentId
              AND m.diagnosis IS NOT NULL
              AND TRIM(m.diagnosis) <> ''
            """)
    boolean existsCompletedDiagnosisByAppointmentId(@Param("appointmentId") Long appointmentId);
}
