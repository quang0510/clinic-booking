package com.clinic.booking.repository;

import com.clinic.booking.entity.MedicalRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    Optional<MedicalRecord> findByAppointmentId(Long appointmentId);

    boolean existsByAppointmentId(Long appointmentId);

    @Query("""
            SELECT COUNT(m) > 0 FROM MedicalRecord m
            WHERE m.appointment.id = :appointmentId
              AND m.diagnosis IS NOT NULL
              AND TRIM(m.diagnosis) <> ''
            """)
    boolean existsCompletedDiagnosisByAppointmentId(@Param("appointmentId") Long appointmentId);
}
