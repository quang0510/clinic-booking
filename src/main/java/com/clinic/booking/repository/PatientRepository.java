package com.clinic.booking.repository;

import com.clinic.booking.entity.Patient;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    @EntityGraph(attributePaths = "user")
    Optional<Patient> findByUserId(Long userId);

    boolean existsByPatientCode(String patientCode);

    long countByPatientCodeStartingWith(String prefix);
}
