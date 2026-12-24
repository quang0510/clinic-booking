package com.clinic.booking.repository;

import com.clinic.booking.entity.Prescription;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    List<Prescription> findByMedicalRecordIdOrderByIdAsc(Long medicalRecordId);

    List<Prescription> findByMedicalRecordIdInOrderByMedicalRecordIdAscIdAsc(Collection<Long> medicalRecordIds);

    void deleteByMedicalRecordId(Long medicalRecordId);
}
