package com.clinic.booking.repository;

import com.clinic.booking.entity.Patient;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    @EntityGraph(attributePaths = "user")
    Optional<Patient> findByUserId(Long userId);

    @EntityGraph(attributePaths = "user")
    Optional<Patient> findWithUserById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Patient p LEFT JOIN FETCH p.user WHERE p.id = :id")
    Optional<Patient> findByIdForUpdate(@Param("id") Long id);

    boolean existsByPatientCode(String patientCode);

    long countByPatientCodeStartingWith(String prefix);

    @Query(value = "SELECT nextval('seq_patient_code')", nativeQuery = true)
    Long nextPatientCodeSequence();

    @EntityGraph(attributePaths = "user")
    @Query(
            value = """
                    SELECT p FROM Patient p
                    LEFT JOIN p.user u
                    WHERE (:keyword IS NULL
                        OR LOWER(p.patientCode) LIKE :keyword ESCAPE '\\'
                        OR LOWER(p.fullName) LIKE :keyword ESCAPE '\\'
                        OR LOWER(p.phone) LIKE :keyword ESCAPE '\\'
                        OR (u IS NOT NULL AND LOWER(u.email) LIKE :keyword ESCAPE '\\'))
                    """,
            countQuery = """
                    SELECT COUNT(p) FROM Patient p
                    LEFT JOIN p.user u
                    WHERE (:keyword IS NULL
                        OR LOWER(p.patientCode) LIKE :keyword ESCAPE '\\'
                        OR LOWER(p.fullName) LIKE :keyword ESCAPE '\\'
                        OR LOWER(p.phone) LIKE :keyword ESCAPE '\\'
                        OR (u IS NOT NULL AND LOWER(u.email) LIKE :keyword ESCAPE '\\'))
                    """
    )
    Page<Patient> searchPatients(@Param("keyword") String keyword, Pageable pageable);

    @Query(value = "SELECT COUNT(*) FROM appointments WHERE patient_id = :patientId", nativeQuery = true)
    long countAppointmentsByPatientId(@Param("patientId") Long patientId);

    @Query(value = "SELECT COUNT(*) FROM medical_records WHERE patient_id = :patientId", nativeQuery = true)
    long countMedicalRecordsByPatientId(@Param("patientId") Long patientId);
}
