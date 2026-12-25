package com.clinic.booking.service;

import com.clinic.booking.dto.specialty.AdminSpecialtyResponse;
import com.clinic.booking.dto.specialty.SaveSpecialtyRequest;
import com.clinic.booking.dto.specialty.UpdateSpecialtyStatusRequest;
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

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SpecialtyServiceTest {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Mock
    private SpecialtyRepository specialtyRepository;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SystemAuditService systemAuditService;

    private SpecialtyService specialtyService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T03:00:00Z"), CLINIC_ZONE);
        specialtyService = new SpecialtyService(
                specialtyRepository,
                doctorRepository,
                userRepository,
                systemAuditService,
                fixedClock
        );
    }

    @Test
    void createSpecialty_ShouldSaveAndRecordAudit_WhenValid() {
        SaveSpecialtyRequest request = new SaveSpecialtyRequest(
                "NEUROLOGY",
                "Thần kinh",
                "Khám và điều trị đau đầu, rối loạn giấc ngủ và bệnh lý thần kinh.",
                null
        );
        User admin = User.builder().id(1L).email("admin@clinic.local").build();

        when(specialtyRepository.existsByCodeIgnoreCase("NEUROLOGY")).thenReturn(false);
        when(specialtyRepository.existsByNameIgnoreCase("Thần kinh")).thenReturn(false);
        when(specialtyRepository.saveAndFlush(any(Specialty.class))).thenAnswer(inv -> {
            Specialty s = inv.getArgument(0);
            s.setId(99L);
            return s;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        AdminSpecialtyResponse response = specialtyService.createSpecialty(request, 1L, "127.0.0.1");

        assertThat(response.id()).isEqualTo(99L);
        assertThat(response.code()).isEqualTo("NEUROLOGY");
        assertThat(response.name()).isEqualTo("Thần kinh");
        assertThat(response.isActive()).isTrue();
        assertThat(response.doctorCount()).isZero();
        verify(systemAuditService).record(
                eq(admin),
                eq("CREATE_SPECIALTY"),
                eq("SPECIALTY"),
                eq("99"),
                eq("127.0.0.1"),
                any()
        );
    }

    @Test
    void createSpecialty_ShouldThrow409_WhenCodeAlreadyExists() {
        SaveSpecialtyRequest request = new SaveSpecialtyRequest(
                "CARDIOLOGY",
                "Tim mạch mới",
                "Mô tả chuyên khoa tim mạch mới đầy đủ hơn 10 ký tự.",
                true
        );
        when(specialtyRepository.existsByCodeIgnoreCase("CARDIOLOGY")).thenReturn(true);

        assertThatThrownBy(() -> specialtyService.createSpecialty(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SPECIALTY_CODE_EXISTS");
                });

        verify(specialtyRepository, never()).save(any());
    }

    @Test
    void createSpecialty_ShouldThrow409_WhenNameAlreadyExists() {
        SaveSpecialtyRequest request = new SaveSpecialtyRequest(
                "CARDIO_NEW",
                "Nội Tim mạch",
                "Mô tả chuyên khoa tim mạch mới đầy đủ hơn 10 ký tự.",
                true
        );
        when(specialtyRepository.existsByCodeIgnoreCase("CARDIO_NEW")).thenReturn(false);
        when(specialtyRepository.existsByNameIgnoreCase("Nội Tim mạch")).thenReturn(true);

        assertThatThrownBy(() -> specialtyService.createSpecialty(request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("SPECIALTY_NAME_EXISTS");
                });
    }

    @Test
    void updateSpecialtyStatus_ShouldThrow400_WhenDeactivatingWithUpcomingAppointments_BR06() {
        Specialty cardiology = Specialty.builder()
                .id(2L)
                .code("CARDIOLOGY")
                .name("Nội Tim mạch")
                .description("Khám tim mạch")
                .isActive(true)
                .build();

        when(specialtyRepository.findById(2L)).thenReturn(Optional.of(cardiology));
        when(specialtyRepository.countUpcomingAppointmentsBySpecialtyId(
                eq(2L),
                eq(LocalDate.of(2026, 12, 20)),
                eq(LocalTime.of(10, 0))
        )).thenReturn(2L);

        assertThatThrownBy(() -> specialtyService.updateSpecialtyStatus(
                2L,
                new UpdateSpecialtyStatusRequest(false),
                1L,
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("SPECIALTY_HAS_UPCOMING_APPOINTMENTS");
                    assertThat(be.getMessage()).contains("2").contains("BR-06");
                });

        assertThat(cardiology.getIsActive()).isTrue();
        verify(specialtyRepository, never()).save(any());
    }

    @Test
    void updateSpecialtyStatus_ShouldDeactivate_WhenNoUpcomingAppointments() {
        Specialty dermatology = Specialty.builder()
                .id(4L)
                .code("DERMATOLOGY")
                .name("Da liễu")
                .description("Khám da liễu")
                .isActive(true)
                .build();
        User admin = User.builder().id(1L).email("admin@clinic.local").build();

        when(specialtyRepository.findById(4L)).thenReturn(Optional.of(dermatology));
        when(specialtyRepository.countUpcomingAppointmentsBySpecialtyId(eq(4L), any(), any())).thenReturn(0L);
        when(specialtyRepository.saveAndFlush(any(Specialty.class))).thenAnswer(inv -> inv.getArgument(0));
        when(doctorRepository.countBySpecialtyId(4L)).thenReturn(1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        AdminSpecialtyResponse response = specialtyService.updateSpecialtyStatus(
                4L,
                new UpdateSpecialtyStatusRequest(false),
                1L,
                "127.0.0.1"
        );

        assertThat(response.isActive()).isFalse();
        assertThat(response.doctorCount()).isEqualTo(1L);
        verify(systemAuditService).record(
                eq(admin),
                eq("UPDATE_SPECIALTY_STATUS"),
                eq("SPECIALTY"),
                eq("4"),
                eq("127.0.0.1"),
                any()
        );
    }

    @Test
    void updateSpecialty_ShouldThrow400_WhenDeactivatingViaPutWithUpcomingAppointments() {
        Specialty cardiology = Specialty.builder()
                .id(2L)
                .code("CARDIOLOGY")
                .name("Nội Tim mạch")
                .description("Khám tim mạch")
                .isActive(true)
                .build();
        SaveSpecialtyRequest request = new SaveSpecialtyRequest(
                "CARDIOLOGY",
                "Nội Tim mạch",
                "Cập nhật mô tả và yêu cầu ngừng hoạt động.",
                false
        );

        when(specialtyRepository.findById(2L)).thenReturn(Optional.of(cardiology));
        when(specialtyRepository.existsByCodeIgnoreCaseAndIdNot("CARDIOLOGY", 2L)).thenReturn(false);
        when(specialtyRepository.existsByNameIgnoreCaseAndIdNot("Nội Tim mạch", 2L)).thenReturn(false);
        when(specialtyRepository.countUpcomingAppointmentsBySpecialtyId(eq(2L), any(), any())).thenReturn(1L);

        assertThatThrownBy(() -> specialtyService.updateSpecialty(2L, request, 1L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("SPECIALTY_HAS_UPCOMING_APPOINTMENTS");
                });
    }

    @Test
    void searchAdminSpecialties_ShouldThrow400_WhenKeywordTooLong() {
        String longKeyword = "a".repeat(101);

        assertThatThrownBy(() -> specialtyService.searchAdminSpecialties(longKeyword, null))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_KEYWORD");
                });
    }
}
