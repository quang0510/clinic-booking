package com.clinic.booking.repository;

import com.clinic.booking.entity.Specialty;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface SpecialtyRepository extends JpaRepository<Specialty, Long> {

    List<Specialty> findAllByIsActiveTrueOrderByNameAsc();

    Optional<Specialty> findByCode(String code);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    @Query("""
            SELECT s FROM Specialty s
            WHERE (:isActive IS NULL OR s.isActive = :isActive)
              AND (:keyword IS NULL OR :keyword = ''
                   OR LOWER(s.code) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(s.name) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(s.description) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\')
            ORDER BY s.name ASC
            """)
    List<Specialty> searchSpecialties(
            @Param("keyword") String keyword,
            @Param("isActive") Boolean isActive
    );

    @Query(value = """
            SELECT COUNT(*)
            FROM appointments a
            JOIN doctors d ON a.doctor_id = d.id
            JOIN time_slots ts ON a.time_slot_id = ts.id
            WHERE d.specialty_id = :specialtyId
              AND a.status IN ('PENDING', 'CONFIRMED', 'CHECKED_IN')
              AND (ts.slot_date > :today OR (ts.slot_date = :today AND ts.end_time > :nowTime))
            """, nativeQuery = true)
    long countUpcomingAppointmentsBySpecialtyId(
            @Param("specialtyId") Long specialtyId,
            @Param("today") LocalDate today,
            @Param("nowTime") LocalTime nowTime
    );

    @Query(value = """
            SELECT d.specialty_id, COUNT(*)
            FROM appointments a
            JOIN doctors d ON a.doctor_id = d.id
            JOIN time_slots ts ON a.time_slot_id = ts.id
            WHERE a.status IN ('PENDING', 'CONFIRMED', 'CHECKED_IN')
              AND (ts.slot_date > :today OR (ts.slot_date = :today AND ts.end_time > :nowTime))
            GROUP BY d.specialty_id
            """, nativeQuery = true)
    List<Object[]> countUpcomingAppointmentsGroupedBySpecialty(
            @Param("today") LocalDate today,
            @Param("nowTime") LocalTime nowTime
    );
}
