package com.clinic.booking.repository;

import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.UserStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {

    @EntityGraph(attributePaths = {"user", "specialty"})
    Optional<Doctor> findWithDetailsById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Doctor d JOIN FETCH d.user JOIN FETCH d.specialty WHERE d.id = :id")
    Optional<Doctor> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"user", "specialty"})
    Optional<Doctor> findWithDetailsByUserId(Long userId);

    Optional<Doctor> findByUserId(Long userId);

    boolean existsByUserId(Long userId);

    boolean existsByLicenseNumberIgnoreCase(String licenseNumber);

    boolean existsByLicenseNumberIgnoreCaseAndIdNot(String licenseNumber, Long id);

    long countBySpecialtyId(Long specialtyId);

    long countBySpecialtyIdAndStatus(Long specialtyId, DoctorStatus status);

    @Query("""
            SELECT COUNT(d) FROM Doctor d
            JOIN d.user u
            WHERE d.specialty.id = :specialtyId
              AND d.status = :doctorStatus
              AND u.status = :userStatus
              AND u.role = com.clinic.booking.entity.Role.DOCTOR
            """)
    long countActiveBookableDoctorsBySpecialtyId(
            @Param("specialtyId") Long specialtyId,
            @Param("doctorStatus") DoctorStatus doctorStatus,
            @Param("userStatus") UserStatus userStatus
    );

    @Query("SELECT d.specialty.id, COUNT(d) FROM Doctor d GROUP BY d.specialty.id")
    List<Object[]> countDoctorsGroupedBySpecialty();

    @Query("""
            SELECT d.specialty.id, COUNT(d) FROM Doctor d
            JOIN d.user u
            WHERE d.status = com.clinic.booking.entity.DoctorStatus.ACTIVE
              AND u.status = com.clinic.booking.entity.UserStatus.ACTIVE
              AND u.role = com.clinic.booking.entity.Role.DOCTOR
            GROUP BY d.specialty.id
            """)
    List<Object[]> countActiveDoctorsGroupedBySpecialty();

    @EntityGraph(attributePaths = {"user", "specialty"})
    @Query("""
            SELECT d FROM Doctor d
            JOIN d.user u
            JOIN d.specialty s
            WHERE (:specialtyId IS NULL OR s.id = :specialtyId)
              AND (:status IS NULL OR d.status = :status)
              AND (:keyword IS NULL OR :keyword = ''
                   OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(d.licenseNumber) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(d.title) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(s.name) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\')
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
              AND u.role = com.clinic.booking.entity.Role.DOCTOR
              AND (:specialtyId IS NULL OR s.id = :specialtyId)
              AND (:keyword IS NULL OR :keyword = ''
                   OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(d.title) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(s.name) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(COALESCE(d.bio, '')) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
                   OR LOWER(COALESCE(d.roomNumber, '')) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\')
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
              AND u.role = com.clinic.booking.entity.Role.DOCTOR
            """)
    Optional<Doctor> findActiveById(@Param("id") Long id);
}
