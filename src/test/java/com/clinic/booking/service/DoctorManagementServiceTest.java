package com.clinic.booking.service;

import com.clinic.booking.dto.doctor.AdminDoctorResponse;
import com.clinic.booking.dto.doctor.SaveDoctorProfileRequest;
import com.clinic.booking.dto.doctor.UpdateDoctorStatusRequest;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.User;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorManagementServiceTest {

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SpecialtyRepository specialtyRepository;

    @Mock
    private SystemAuditService systemAuditService;

    private DoctorManagementService doctorManagementService;

    @BeforeEach
    void setUp() {
        doctorManagementService = new DoctorManagementService(
                doctorRepository,
                userRepository,
                specialtyRepository,
                systemAuditService
        );
    }

    @Test
    void createDoctor_ShouldSaveAndAudit_WhenValid() {
        User doctorUser = User.builder()
                .id(10L)
                .fullName("BS. Hoàng Gia Minh")
                .email("bs.minh@clinic.local")
                .phone("0909000010")
                .role(Role.DOCTOR)
                .build();
        User admin = User.builder().id(1L).email("admin@clinic.local").build();
        Specialty pediatrics = Specialty.builder()
                .id(5L)
                .code("PEDIATRICS")
                .name("Nhi khoa")
                .isActive(true)
                .build();

        SaveDoctorProfileRequest request = new SaveDoctorProfileRequest(
                10L,
                5L,
                "ThS.BS",
                "CCHN-12345",
                10,
                new BigDecimal("250000.00"),
                "P.301",
                "Chuyên sâu Nhi khoa tổng quát.",
                null,
                null
        );

        when(userRepository.findById(10L)).thenReturn(Optional.of(doctorUser));
        when(doctorRepository.existsByUserId(10L)).thenReturn(false);
        when(specialtyRepository.findById(5L)).thenReturn(Optional.of(pediatrics));
        when(doctorRepository.existsByLicenseNumberIgnoreCase("CCHN-12345")).thenReturn(false);
        when(doctorRepository.saveAndFlush(any(Doctor.class))).thenAnswer(inv -> {
            Doctor d = inv.getArgument(0);
            d.setId(50L);
            return d;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        AdminDoctorResponse response = doctorManagementService.createDoctor(request, 1L, "127.0.0.1");

        assertThat(response.id()).isEqualTo(50L);
        assertThat(response.licenseNumber()).isEqualTo("CCHN-12345");
        assertThat(response.specialtyCode()).isEqualTo("PEDIATRICS");
        assertThat(response.consultationFee()).isEqualByComparingTo("250000.00");
        assertThat(response.status()).isEqualTo(DoctorStatus.ACTIVE);
        verify(systemAuditService).record(
                eq(admin),
                eq("CREATE_DOCTOR_PROFILE"),
                eq("DOCTOR"),
                eq("50"),
                eq("127.0.0.1"),
                any()
        );
    }

    @Test
    void createDoctor_ShouldThrow400_WhenSpecialtyIsInactive_BR06() {
        User doctorUser = User.builder().id(10L).role(Role.DOCTOR).build();
        Specialty inactiveSpecialty = Specialty.builder()
                .id(5L)
                .code("OLD_SPEC")
                .name("Chuyên khoa ngừng hoạt động")
                .isActive(false)
                .build();

        SaveDoctorProfileRequest request = new SaveDoctorProfileRequest(
                10L, 5L, "BS.CKI", "CCHN-99999", 5, new BigDecimal("200000"), null, null, null, null
        );

        when(userRepository.findById(10L)).thenReturn(Optional.of(doctorUser));
        when(doctorRepository.existsByUserId(10L)).thenReturn(false);
        when(specialtyRepository.findById(5L)).thenReturn(Optional.of(inactiveSpecialty));

        assertThatThrownBy(() -> doctorManagementService.createDoctor(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("SPECIALTY_INACTIVE");
                });
        verify(doctorRepository, never()).save(any());
    }

    @Test
    void createDoctor_ShouldThrow409_WhenLicenseNumberAlreadyExists() {
        User doctorUser = User.builder().id(10L).role(Role.DOCTOR).build();
        Specialty activeSpecialty = Specialty.builder().id(5L).code("PEDIATRICS").name("Nhi khoa").isActive(true).build();
        SaveDoctorProfileRequest request = new SaveDoctorProfileRequest(
                10L, 5L, "BS.CKI", "CCHN-12345", 5, new BigDecimal("250000"), null, null, null, null
        );

        when(userRepository.findById(10L)).thenReturn(Optional.of(doctorUser));
        when(doctorRepository.existsByUserId(10L)).thenReturn(false);
        when(specialtyRepository.findById(5L)).thenReturn(Optional.of(activeSpecialty));
        when(doctorRepository.existsByLicenseNumberIgnoreCase("CCHN-12345")).thenReturn(true);

        assertThatThrownBy(() -> doctorManagementService.createDoctor(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("LICENSE_NUMBER_EXISTS");
                });
    }

    @Test
    void createDoctor_ShouldThrow400_WhenUserRoleIsNotDoctor() {
        User patientUser = User.builder().id(11L).role(Role.PATIENT).build();
        SaveDoctorProfileRequest request = new SaveDoctorProfileRequest(
                11L, 5L, "BS.CKI", "CCHN-12346", 5, new BigDecimal("250000"), null, null, null, null
        );

        when(userRepository.findById(11L)).thenReturn(Optional.of(patientUser));

        assertThatThrownBy(() -> doctorManagementService.createDoctor(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("USER_NOT_DOCTOR");
                });
    }

    @Test
    void createDoctor_ShouldThrow409_WhenDoctorProfileAlreadyExistsForUser() {
        User doctorUser = User.builder().id(10L).role(Role.DOCTOR).build();
        SaveDoctorProfileRequest request = new SaveDoctorProfileRequest(
                10L, 5L, "BS.CKI", "CCHN-12347", 5, new BigDecimal("250000"), null, null, null, null
        );

        when(userRepository.findById(10L)).thenReturn(Optional.of(doctorUser));
        when(doctorRepository.existsByUserId(10L)).thenReturn(true);

        assertThatThrownBy(() -> doctorManagementService.createDoctor(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("DOCTOR_PROFILE_ALREADY_EXISTS");
                });
    }

    @Test
    void updateDoctor_ShouldRejectChangingBoundUser() {
        User boundUser = User.builder().id(10L).role(Role.DOCTOR).build();
        Specialty specialty = Specialty.builder().id(5L).code("PEDIATRICS").name("Nhi khoa").isActive(true).build();
        Doctor existing = Doctor.builder()
                .id(50L)
                .user(boundUser)
                .specialty(specialty)
                .title("ThS.BS")
                .licenseNumber("CCHN-12345")
                .status(DoctorStatus.ACTIVE)
                .build();

        SaveDoctorProfileRequest request = new SaveDoctorProfileRequest(
                99L, 5L, "TS.BS", "CCHN-12345", 12, new BigDecimal("300000"), "P.302", null, null, DoctorStatus.ACTIVE
        );

        when(doctorRepository.findWithDetailsById(50L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> doctorManagementService.updateDoctor(50L, request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("DOCTOR_USER_IMMUTABLE");
                });
    }

    @Test
    void updateDoctorStatus_ShouldThrow400_WhenActivatingDoctorInInactiveSpecialty() {
        User boundUser = User.builder().id(10L).fullName("BS. A").role(Role.DOCTOR).build();
        Specialty inactiveSpecialty = Specialty.builder()
                .id(5L)
                .code("OLD")
                .name("Chuyên khoa cũ")
                .isActive(false)
                .build();
        Doctor existing = Doctor.builder()
                .id(50L)
                .user(boundUser)
                .specialty(inactiveSpecialty)
                .status(DoctorStatus.INACTIVE)
                .build();

        when(doctorRepository.findWithDetailsById(50L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> doctorManagementService.updateDoctorStatus(
                50L,
                new UpdateDoctorStatusRequest(DoctorStatus.ACTIVE),
                1L,
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("SPECIALTY_INACTIVE");
                });
    }
}
