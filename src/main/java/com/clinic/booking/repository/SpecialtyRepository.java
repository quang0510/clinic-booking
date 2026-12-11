package com.clinic.booking.repository;

import com.clinic.booking.entity.Specialty;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SpecialtyRepository extends JpaRepository<Specialty, Long> {

    List<Specialty> findAllByIsActiveTrueOrderByNameAsc();

    Optional<Specialty> findByCode(String code);
}
