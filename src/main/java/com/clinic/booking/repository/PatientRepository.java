package com.clinic.booking.repository;

import com.clinic.booking.entity.Patient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    @EntityGraph(attributePaths = "user")
    Optional<Patient> findByUserId(Long userId);

    @EntityGraph(attributePaths = "user")
    Optional<Patient> findWithUserById(Long id);

    boolean existsByPatientCode(String patientCode);

    long countByPatientCodeStartingWith(String prefix);

    @EntityGraph(attributePaths = "user")
    @Query(
            value = """
                    SELECT p FROM Patient p
                    LEFT JOIN p.user u
                    WHERE (:keyword IS NULL
                        OR LOWER(p.patientCode) LIKE :keyword
                        OR LOWER(p.fullName) LIKE :keyword
                        OR LOWER(p.phone) LIKE :keyword
                        OR (u IS NOT NULL AND LOWER(u.email) LIKE :keyword))
                    """,
            countQuery = """
                    SELECT COUNT(p) FROM Patient p
                    LEFT JOIN p.user u
                    WHERE (:keyword IS NULL
                        OR LOWER(p.patientCode) LIKE :keyword
                        OR LOWER(p.fullName) LIKE :keyword
                        OR LOWER(p.phone) LIKE :keyword
                        OR (u IS NOT NULL AND LOWER(u.email) LIKE :keyword))
                    """
    )
    Page<Patient> searchPatients(@Param("keyword") String keyword, Pageable pageable);

    @Query(value = "SELECT COUNT(*) FROM appointments WHERE patient_id = :patientId", nativeQuery = true)
    long countAppointmentsByPatientId(@Param("patientId") Long patientId);

    @Query(value = "SELECT COUNT(*) FROM medical_records WHERE patient_id = :patientId", nativeQuery = true)
    long countMedicalRecordsByPatientId(@Param("patientId") Long patientId);
}
