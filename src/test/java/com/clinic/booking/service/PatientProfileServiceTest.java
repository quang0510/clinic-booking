package com.clinic.booking.service;

import com.clinic.booking.dto.patient.PatientProfileResponse;
import com.clinic.booking.dto.patient.UpdatePatientProfileRequest;
import com.clinic.booking.entity.Gender;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatientProfileServiceTest {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SystemAuditService systemAuditService;

    private Clock fixedClock;
    private PatientProfileService patientProfileService;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-12-20T06:00:00Z"), CLINIC_ZONE);
        patientProfileService = new PatientProfileService(
                patientRepository,
                userRepository,
                systemAuditService,
                fixedClock
        );
    }

    @Test
    void getMyProfile_returnsPatientProfileResponse() {
        User user = sampleUser();
        Patient patient = samplePatient(user);
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));

        PatientProfileResponse response = patientProfileService.getMyProfile(10L);

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.patientCode()).isEqualTo("PAT-20261201-0001");
        assertThat(response.email()).isEqualTo("patient1@clinic.local");
        assertThat(response.bloodType()).isEqualTo("O+");
        assertThat(response.allergies()).isEqualTo("Dị ứng Penicillin");
    }

    @Test
    void getMyProfile_throwsNotFoundWhenMissing() {
        when(patientRepository.findByUserId(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> patientProfileService.getMyProfile(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Không tìm thấy hồ sơ bệnh nhân");
    }

    @Test
    void updateMyProfile_updatesPatientAndSyncsUserAndDefaultsBlankBloodType() {
        User user = sampleUser();
        Patient patient = samplePatient(user);
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(patientRepository.saveAndFlush(any(Patient.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdatePatientProfileRequest request = new UpdatePatientProfileRequest(
                "  Nguyễn Minh Khôi Mới  ",
                "0913999888",
                LocalDate.of(1990, 6, 15),
                Gender.MALE,
                "  123 Lê Lợi, Hà Nội  ",
                "   ",
                "  Dị ứng Penicillin  ",
                "  Hen phế quản nhẹ  ",
                "  Nguyễn Thị Lan  ",
                "   "
        );

        PatientProfileResponse response = patientProfileService.updateMyProfile(10L, request, "127.0.0.1");

        assertThat(response.fullName()).isEqualTo("Nguyễn Minh Khôi Mới");
        assertThat(response.phone()).isEqualTo("0913999888");
        assertThat(response.dateOfBirth()).isEqualTo(LocalDate.of(1990, 6, 15));
        assertThat(response.address()).isEqualTo("123 Lê Lợi, Hà Nội");
        assertThat(response.bloodType()).isEqualTo("UNKNOWN");
        assertThat(response.allergies()).isEqualTo("Dị ứng Penicillin");
        assertThat(response.chronicConditions()).isEqualTo("Hen phế quản nhẹ");
        assertThat(response.emergencyContactPhone()).isNull();

        assertThat(user.getFullName()).isEqualTo("Nguyễn Minh Khôi Mới");
        assertThat(user.getPhone()).isEqualTo("0913999888");
        verify(userRepository).save(user);
        verify(systemAuditService).record(
                eq(user),
                eq("UPDATE_PATIENT_PROFILE"),
                eq("PATIENTS"),
                eq("100"),
                eq("127.0.0.1"),
                any()
        );
    }

    @Test
    void updateMyProfile_rejectsFutureOrTodayDateOfBirth() {
        User user = sampleUser();
        Patient patient = samplePatient(user);
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));

        UpdatePatientProfileRequest futureRequest = new UpdatePatientProfileRequest(
                "Nguyễn Minh Khôi", "0913000001", LocalDate.of(2030, 1, 1),
                Gender.MALE, null, "O+", null, null, null, null
        );
        assertThatThrownBy(() -> patientProfileService.updateMyProfile(10L, futureRequest, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Ngày sinh phải nhỏ hơn ngày hiện tại");

        UpdatePatientProfileRequest todayRequest = new UpdatePatientProfileRequest(
                "Nguyễn Minh Khôi", "0913000001", LocalDate.of(2026, 12, 20),
                Gender.MALE, null, "O+", null, null, null, null
        );
        assertThatThrownBy(() -> patientProfileService.updateMyProfile(10L, todayRequest, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Ngày sinh phải nhỏ hơn ngày hiện tại");
    }

    @Test
    void updateMyProfile_rejectsBirthYearBefore1900OrAgeOver130() {
        User user = sampleUser();
        Patient patient = samplePatient(user);
        when(patientRepository.findByUserId(10L)).thenReturn(Optional.of(patient));

        UpdatePatientProfileRequest tooOldRequest = new UpdatePatientProfileRequest(
                "Nguyễn Minh Khôi", "0913000001", LocalDate.of(1895, 5, 1),
                Gender.MALE, null, "O+", null, null, null, null
        );

        assertThatThrownBy(() -> patientProfileService.updateMyProfile(10L, tooOldRequest, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("1900");
    }

    private User sampleUser() {
        return User.builder()
                .id(10L)
                .email("patient1@clinic.local")
                .fullName("Nguyễn Minh Khôi")
                .phone("0913000001")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Patient samplePatient(User user) {
        return Patient.builder()
                .id(100L)
                .user(user)
                .patientCode("PAT-20261201-0001")
                .fullName("Nguyễn Minh Khôi")
                .phone("0913000001")
                .dateOfBirth(LocalDate.of(1988, 5, 14))
                .gender(Gender.MALE)
                .bloodType("O+")
                .allergies("Dị ứng Penicillin")
                .build();
    }
}
