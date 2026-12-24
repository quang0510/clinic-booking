package com.clinic.booking.repository;

import com.clinic.booking.entity.Prescription;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    List<Prescription> findByMedicalRecordIdOrderByIdAsc(Long medicalRecordId);

    void deleteByMedicalRecordId(Long medicalRecordId);
}
