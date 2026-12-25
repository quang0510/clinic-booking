package com.clinic.booking.service;

import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.patient.CreateWalkInPatientRequest;
import com.clinic.booking.dto.patient.PatientSummaryResponse;
import com.clinic.booking.dto.patient.UpdateAdminPatientRequest;
import com.clinic.booking.entity.Gender;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.RefreshTokenRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatientManagementServiceTest {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private SystemAuditService systemAuditService;

    private PatientManagementService patientManagementService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T06:00:00Z"), CLINIC_ZONE);
        patientManagementService = new PatientManagementService(
                patientRepository,
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                systemAuditService,
                fixedClock
        );
    }

    @Test
    void searchPatients_validKeyword_normalizesAndPaginates() {
        Patient walkIn = Patient.builder()
                .id(11L)
                .user(null)
                .patientCode("PAT-20261220-0001")
                .fullName("Phạm Quốc Bảo")
                .phone("0913000003")
                .dateOfBirth(LocalDate.of(1979, 3, 8))
                .gender(Gender.MALE)
                .build();

        when(patientRepository.searchPatients(eq("%0913000003%"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(walkIn)));

        PageResponse<PatientSummaryResponse> page = patientManagementService.searchPatients("  0913000003  ", 0, 20);

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).isWalkIn()).isTrue();
        assertThat(page.content().get(0).userId()).isNull();
        assertThat(page.content().get(0).patientCode()).isEqualTo("PAT-20261220-0001");
    }

    @Test
    void searchPatients_keywordExceeds100Chars_throws400() {
        String tooLong = "a".repeat(101);
        assertThatThrownBy(() -> patientManagementService.searchPatients(tooLong, 0, 20))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_KEYWORD");
                });
    }

    @Test
    void createWalkInPatient_withoutEmail_createsNullUserAndUniqueCode_TC03() {
        User receptionist = User.builder().id(2L).email("reception@clinic.local").role(Role.RECEPTIONIST).build();
        when(userRepository.findById(2L)).thenReturn(Optional.of(receptionist));
        when(patientRepository.countByPatientCodeStartingWith("PAT-20261220-")).thenReturn(0L);
        when(patientRepository.existsByPatientCode("PAT-20261220-0001")).thenReturn(false);
        when(patientRepository.saveAndFlush(any(Patient.class))).thenAnswer(inv -> {
            Patient p = inv.getArgument(0);
            p.setId(50L);
            return p;
        });

        CreateWalkInPatientRequest request = new CreateWalkInPatientRequest(
                "  Lê Văn Khách  ",
                " 0912345678 ",
                LocalDate.of(1992, 6, 15),
                Gender.MALE,
                null,
                " 20 Láng Hạ, Hà Nội ",
                "Lê Thị Người Nhà",
                "0988777666"
        );

        PatientSummaryResponse response = patientManagementService.createWalkInPatient(request, 2L, "127.0.0.1");

        assertThat(response.id()).isEqualTo(50L);
        assertThat(response.userId()).isNull();
        assertThat(response.isWalkIn()).isTrue();
        assertThat(response.email()).isNull();
        assertThat(response.patientCode()).isEqualTo("PAT-20261220-0001");
        assertThat(response.fullName()).isEqualTo("Lê Văn Khách");
        assertThat(response.phone()).isEqualTo("0912345678");
        assertThat(response.address()).isEqualTo("20 Láng Hạ, Hà Nội");

        verify(userRepository, never()).save(any(User.class));
        verify(systemAuditService).record(eq(receptionist), eq("CREATE_WALK_IN_PATIENT"), eq("PATIENTS"), eq("50"), eq("127.0.0.1"), anyString());
    }

    @Test
    void createWalkInPatient_duplicateEmail_throws409Conflict_FR_PAT_02_E1() {
        User existingUser = User.builder().id(7L).email("patient1@clinic.local").role(Role.PATIENT).build();
        Patient existingPatient = Patient.builder().id(1L).user(existingUser).patientCode("PAT-20261201-0001").build();
        when(userRepository.findByEmailIgnoreCase("patient1@clinic.local")).thenReturn(Optional.of(existingUser));
        when(patientRepository.findByUserId(7L)).thenReturn(Optional.of(existingPatient));

        CreateWalkInPatientRequest request = new CreateWalkInPatientRequest(
                "Trùng Email",
                "0912345678",
                LocalDate.of(1990, 1, 1),
                Gender.FEMALE,
                "PATIENT1@clinic.local",
                null,
                null,
                null
        );

        assertThatThrownBy(() -> patientManagementService.createWalkInPatient(request, 2L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("EMAIL_ALREADY_EXISTS");
                    assertThat(be.getMessage()).contains("PAT-20261201-0001");
                });

        verify(patientRepository, never()).save(any());
    }

    @Test
    void createWalkInPatient_futureDateOfBirth_throws400() {
        CreateWalkInPatientRequest request = new CreateWalkInPatientRequest(
                "Bệnh nhân tương lai",
                "0912345678",
                LocalDate.of(2026, 12, 21),
                Gender.MALE,
                null,
                null,
                null,
                null
        );

        assertThatThrownBy(() -> patientManagementService.createWalkInPatient(request, 2L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_DATE_OF_BIRTH");
                });
    }

    @Test
    void updatePatientAdminInfo_syncsLinkedUserAndPreservesOmittedFields() {
        User linkedUser = User.builder()
                .id(7L)
                .email("patient1@clinic.local")
                .fullName("Tên cũ")
                .phone("0900000001")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();
        Patient patient = Patient.builder()
                .id(1L)
                .user(linkedUser)
                .patientCode("PAT-20261201-0001")
                .fullName("Tên cũ")
                .phone("0900000001")
                .emergencyContactName("Người thân cũ")
                .emergencyContactPhone("0999888777")
                .build();

        when(patientRepository.findWithUserById(1L)).thenReturn(Optional.of(patient));
        when(patientRepository.saveAndFlush(any(Patient.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.empty());

        UpdateAdminPatientRequest request = new UpdateAdminPatientRequest(
                "Nguyễn Văn Mới",
                "0913111222",
                LocalDate.of(1990, 4, 20),
                Gender.MALE,
                "99 Xuân Thủy, Hà Nội",
                null,
                null
        );

        PatientSummaryResponse updated = patientManagementService.updatePatientAdminInfo(1L, request, 2L, "127.0.0.1");

        assertThat(updated.fullName()).isEqualTo("Nguyễn Văn Mới");
        assertThat(updated.phone()).isEqualTo("0913111222");
        assertThat(updated.emergencyContactName()).isEqualTo("Người thân cũ");
        assertThat(linkedUser.getFullName()).isEqualTo("Nguyễn Văn Mới");
        assertThat(linkedUser.getPhone()).isEqualTo("0913111222");
        verify(userRepository).save(linkedUser);
    }

    @Test
    void deletePatient_withAppointmentsOrMedicalRecords_throws409Conflict_BR05() {
        Patient patient = Patient.builder().id(1L).patientCode("PAT-20261201-0001").build();
        when(patientRepository.findWithUserById(1L)).thenReturn(Optional.of(patient));
        when(patientRepository.countAppointmentsByPatientId(1L)).thenReturn(1L);
        when(patientRepository.countMedicalRecordsByPatientId(1L)).thenReturn(0L);

        assertThatThrownBy(() -> patientManagementService.deletePatient(1L, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("PATIENT_HAS_CLINICAL_HISTORY");
                });

        verify(patientRepository, never()).delete(any());
    }

    @Test
    void deletePatient_withoutClinicalHistory_deletesSuccessfully_BR05() {
        Patient walkIn = Patient.builder().id(3L).user(null).patientCode("PAT-20261201-0003").build();
        when(patientRepository.findWithUserById(3L)).thenReturn(Optional.of(walkIn));
        when(patientRepository.countAppointmentsByPatientId(3L)).thenReturn(0L);
        when(patientRepository.countMedicalRecordsByPatientId(3L)).thenReturn(0L);
        when(userRepository.findById(1L)).thenReturn(Optional.empty());

        patientManagementService.deletePatient(3L, 1L, "127.0.0.1");

        verify(patientRepository).delete(walkIn);
        verify(systemAuditService).record(eq(null), eq("DELETE_PATIENT_PROFILE"), eq("PATIENTS"), eq("3"), eq("127.0.0.1"), anyString());
    }

    @Test
    void deactivatePatientAccount_revokesTokensAndSetsInactive_BR05() {
        User linkedUser = User.builder()
                .id(8L)
                .email("patient2@clinic.local")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();
        Patient patient = Patient.builder()
                .id(2L)
                .user(linkedUser)
                .patientCode("PAT-20261201-0002")
                .fullName("Trần Ngọc Linh")
                .phone("0913000002")
                .build();

        when(patientRepository.findWithUserById(2L)).thenReturn(Optional.of(patient));
        when(userRepository.findById(1L)).thenReturn(Optional.empty());

        PatientSummaryResponse response = patientManagementService.deactivatePatientAccount(2L, 1L, "127.0.0.1");

        assertThat(response.accountStatus()).isEqualTo(UserStatus.INACTIVE);
        assertThat(linkedUser.getStatus()).isEqualTo(UserStatus.INACTIVE);
        ArgumentCaptor<LocalDateTime> timeCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(8L), timeCaptor.capture());
        assertThat(timeCaptor.getValue()).isEqualTo(LocalDateTime.of(2026, 12, 20, 13, 0));
    }

    @Test
    void deactivatePatientAccount_walkInWithoutUser_throws400() {
        Patient walkIn = Patient.builder().id(3L).user(null).patientCode("PAT-20261201-0003").build();
        when(patientRepository.findWithUserById(3L)).thenReturn(Optional.of(walkIn));

        assertThatThrownBy(() -> patientManagementService.deactivatePatientAccount(3L, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("WALK_IN_NO_USER_ACCOUNT");
                });
    }
}
