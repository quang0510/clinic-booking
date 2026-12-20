package com.clinic.booking.repository;

import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {

    @EntityGraph(attributePaths = {"user", "specialty"})
    Optional<Doctor> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"user", "specialty"})
    Optional<Doctor> findWithDetailsByUserId(Long userId);

    Optional<Doctor> findByUserId(Long userId);

    boolean existsByUserId(Long userId);

    boolean existsByLicenseNumberIgnoreCase(String licenseNumber);

    boolean existsByLicenseNumberIgnoreCaseAndIdNot(String licenseNumber, Long id);

    long countBySpecialtyId(Long specialtyId);

    long countBySpecialtyIdAndStatus(Long specialtyId, DoctorStatus status);

    @Query("SELECT d.specialty.id, COUNT(d) FROM Doctor d GROUP BY d.specialty.id")
    List<Object[]> countDoctorsGroupedBySpecialty();

    @Query("SELECT d.specialty.id, COUNT(d) FROM Doctor d WHERE d.status = com.clinic.booking.entity.DoctorStatus.ACTIVE GROUP BY d.specialty.id")
    List<Object[]> countActiveDoctorsGroupedBySpecialty();

    @EntityGraph(attributePaths = {"user", "specialty"})
    @Query("""
            SELECT d FROM Doctor d
            JOIN d.user u
            JOIN d.specialty s
            WHERE (:specialtyId IS NULL OR s.id = :specialtyId)
              AND (:status IS NULL OR d.status = :status)
              AND (:keyword IS NULL OR :keyword = ''
                   OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(d.licenseNumber) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(d.title) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(s.name) LIKE LOWER(CONCAT('%', :keyword, '%')))
            ORDER BY u.fullName ASC
            """)
    List<Doctor> searchAdminDoctors(
            @Param("specialtyId") Long specialtyId,
            @Param("status") DoctorStatus status,
            @Param("keyword") String keyword
    );

    @EntityGraph(attributePaths = {"user", "specialty"})
    @Query("""
            SELECT d FROM Doctor d
            JOIN d.user u
            JOIN d.specialty s
            WHERE d.status = com.clinic.booking.entity.DoctorStatus.ACTIVE
              AND s.isActive = true
              AND u.status = com.clinic.booking.entity.UserStatus.ACTIVE
              AND (:specialtyId IS NULL OR s.id = :specialtyId)
              AND (:keyword IS NULL OR :keyword = ''
                   OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(d.title) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(s.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(COALESCE(d.bio, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(COALESCE(d.roomNumber, '')) LIKE LOWER(CONCAT('%', :keyword, '%')))
            ORDER BY u.fullName ASC
            """)
    List<Doctor> searchActiveDoctors(
            @Param("specialtyId") Long specialtyId,
            @Param("keyword") String keyword
    );

    @EntityGraph(attributePaths = {"user", "specialty"})
    @Query("""
            SELECT d FROM Doctor d
            JOIN d.user u
            JOIN d.specialty s
            WHERE d.id = :id
              AND d.status = com.clinic.booking.entity.DoctorStatus.ACTIVE
              AND s.isActive = true
              AND u.status = com.clinic.booking.entity.UserStatus.ACTIVE
            """)
    Optional<Doctor> findActiveById(@Param("id") Long id);
}
