package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.PageResponse;
import com.clinic.booking.dto.emr.MedicalRecordResponse;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.MedicalRecord;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Prescription;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.User;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.exception.ResourceNotFoundException;
import com.clinic.booking.repository.AppointmentRepository;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.PrescriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task T23 (F09): Unit tests cho truy vấn lịch sử & chi tiết hồ sơ bệnh án (FR-EMR-02, BR-18, TC-13).
 */
@ExtendWith(MockitoExtension.class)
class MedicalRecordQueryServiceTest {

    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 12, 24, 15, 0, 0);
    private static final Clock FIXED_CLOCK = Clock.fixed(
            FIXED_NOW.atZone(TimeConfig.CLINIC_ZONE).toInstant(),
            TimeConfig.CLINIC_ZONE
    );

    @Mock
    private MedicalRecordRepository medicalRecordRepository;
    @Mock
    private PrescriptionRepository prescriptionRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private DoctorRepository doctorRepository;
    @Mock
    private PatientRepository patientRepository;
    @Mock
    private SystemAuditService systemAuditService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private MedicalRecordService medicalRecordService;

    private User doctorUser;
    private Doctor assignedDoctor;
    private Doctor unrelatedDoctor;
    private User patientUser;
    private Patient patientX;
    private Patient patientY;

    @BeforeEach
    void setUp() {
        medicalRecordService = new MedicalRecordService(
                medicalRecordRepository,
                prescriptionRepository,
                appointmentRepository,
                doctorRepository,
                patientRepository,
                systemAuditService,
                eventPublisher,
                FIXED_CLOCK
        );

        Specialty specialty = Specialty.builder()
                .id(1L)
                .code("INTERNAL_MEDICINE")
                .name("Nội tổng quát")
                .build();

        doctorUser = User.builder()
                .id(10L)
                .email("bs.nguyen@clinic.vn")
                .fullName("BS. Nguyễn Văn A")
                .role(Role.DOCTOR)
                .build();

        assignedDoctor = Doctor.builder()
                .id(100L)
                .user(doctorUser)
                .specialty(specialty)
                .build();

        User otherDoctorUser = User.builder()
                .id(11L)
                .email("bs.khac@clinic.vn")
                .fullName("BS. Trần Văn B")
                .role(Role.DOCTOR)
                .build();

        unrelatedDoctor = Doctor.builder()
                .id(101L)
                .user(otherDoctorUser)
                .specialty(specialty)
                .build();

        patientUser = User.builder()
                .id(20L)
                .email("patient.x@clinic.vn")
                .fullName("Nguyễn Thị X")
                .role(Role.PATIENT)
                .build();

        patientX = Patient.builder()
                .id(200L)
                .user(patientUser)
                .patientCode("PT-000200")
                .fullName("Nguyễn Thị X")
                .build();

        User patientYUser = User.builder()
                .id(21L)
                .email("patient.y@clinic.vn")
                .fullName("Lê Văn Y")
                .role(Role.PATIENT)
                .build();

        patientY = Patient.builder()
                .id(201L)
                .user(patientYUser)
                .patientCode("PT-000201")
                .fullName("Lê Văn Y")
                .build();
    }

    @Test
    @DisplayName("FR-EMR-02 AC-1: Bác sĩ có lịch khám với bệnh nhân X xem đủ 3 hồ sơ mới nhất trước & ghi audit log")
    void getPatientMedicalRecords_doctorWithAppointment_returnsRecordsAndAudits() {
        MedicalRecord r3 = buildRecord(303L, 3003L, "APT-003", LocalDate.of(2026, 12, 20), "Viêm họng cấp");
        MedicalRecord r2 = buildRecord(302L, 3002L, "APT-002", LocalDate.of(2026, 11, 15), "Viêm dạ dày");
        MedicalRecord r1 = buildRecord(301L, 3001L, "APT-001", LocalDate.of(2026, 10, 10), "Cảm cúm");

        Prescription p3 = Prescription.builder()
                .id(501L)
                .medicalRecord(r3)
                .medicineName("Paracetamol 500mg")
                .dosage("1 viên")
                .frequency("2 lần/ngày")
                .durationDays(5)
                .build();

        when(doctorRepository.findWithDetailsByUserId(10L)).thenReturn(Optional.of(assignedDoctor));
        when(patientRepository.existsById(200L)).thenReturn(true);
        when(appointmentRepository.existsByPatientIdAndDoctorIdAndStatusIn(eq(200L), eq(100L), anyCollection())).thenReturn(true);
        when(medicalRecordRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(r3, r2, r1), PageRequest.of(0, 20), 3));
        when(prescriptionRepository.findByMedicalRecordIdInOrderByMedicalRecordIdAscIdAsc(List.of(303L, 302L, 301L)))
                .thenReturn(List.of(p3));

        PageResponse<MedicalRecordResponse> response = medicalRecordService.getPatientMedicalRecords(
                200L, null, null, 0, 20, 10L, Role.DOCTOR, "127.0.0.1"
        );

        assertThat(response.totalElements()).isEqualTo(3);
        assertThat(response.content()).hasSize(3);
        assertThat(response.content().get(0).id()).isEqualTo(303L);
        assertThat(response.content().get(0).prescriptions()).hasSize(1);
        assertThat(response.content().get(0).prescriptions().get(0).medicineName()).isEqualTo("Paracetamol 500mg");
        assertThat(response.content().get(1).id()).isEqualTo(302L);
        assertThat(response.content().get(1).prescriptions()).isEmpty();
        assertThat(response.content().get(2).id()).isEqualTo(301L);

        verify(systemAuditService).record(
                eq(doctorUser),
                eq("VIEW_PATIENT_MEDICAL_RECORDS"),
                eq("PATIENT"),
                eq("200"),
                eq("127.0.0.1"),
                contains("totalRecords=3")
        );
    }

    @Test
    @DisplayName("FR-EMR-02: Bệnh nhân tự xem lịch sử bệnh án của chính mình (/me và /{id}), không ghi audit bác sĩ")
    void getMyMedicalRecords_patientSelf_succeedsWithoutDoctorAudit() {
        MedicalRecord r1 = buildRecord(301L, 3001L, "APT-001", LocalDate.of(2026, 12, 10), "Viêm xoang");
        when(patientRepository.findByUserId(20L)).thenReturn(Optional.of(patientX));
        when(medicalRecordRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(r1), PageRequest.of(0, 20), 1));
        when(prescriptionRepository.findByMedicalRecordIdInOrderByMedicalRecordIdAscIdAsc(List.of(301L)))
                .thenReturn(List.of());

        PageResponse<MedicalRecordResponse> response = medicalRecordService.getMyMedicalRecords(
                null, null, 0, 20, 20L, "127.0.0.1"
        );

        assertThat(response.totalElements()).isEqualTo(1);
        assertThat(response.content().get(0).diagnosis()).isEqualTo("Viêm xoang");
        verify(systemAuditService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("BR-18 / TC-13: Bệnh nhân khác gọi xem bệnh án bệnh nhân X bị chặn 403 FORBIDDEN_EMR_ACCESS")
    void getPatientMedicalRecords_otherPatient_throwsForbidden() {
        when(patientRepository.findByUserId(21L)).thenReturn(Optional.of(patientY));

        assertThatThrownBy(() -> medicalRecordService.getPatientMedicalRecords(
                200L, null, null, 0, 20, 21L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("FORBIDDEN_EMR_ACCESS");
                });

        verify(medicalRecordRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    @DisplayName("BR-18 / FR-EMR-02 AC-2: Lễ tân và Admin bị chặn 403 FORBIDDEN_EMR_ACCESS")
    void getPatientMedicalRecords_receptionistAndAdmin_throwsForbidden() {
        assertThatThrownBy(() -> medicalRecordService.getPatientMedicalRecords(
                200L, null, null, 0, 20, 99L, Role.RECEPTIONIST, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("FORBIDDEN_EMR_ACCESS");
                });

        assertThatThrownBy(() -> medicalRecordService.getPatientMedicalRecords(
                200L, null, null, 0, 20, 98L, Role.ADMIN, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("FORBIDDEN_EMR_ACCESS");
                });
    }

    @Test
    @DisplayName("BR-18: Bác sĩ không có lịch khám với bệnh nhân X bị chặn 403 FORBIDDEN_EMR_ACCESS")
    void getPatientMedicalRecords_unrelatedDoctor_throwsForbidden() {
        when(doctorRepository.findWithDetailsByUserId(11L)).thenReturn(Optional.of(unrelatedDoctor));
        when(patientRepository.existsById(200L)).thenReturn(true);
        when(appointmentRepository.existsByPatientIdAndDoctorIdAndStatusIn(eq(200L), eq(101L), anyCollection())).thenReturn(false);
        when(medicalRecordRepository.existsByPatientIdAndDoctorId(200L, 101L)).thenReturn(false);

        assertThatThrownBy(() -> medicalRecordService.getPatientMedicalRecords(
                200L, null, null, 0, 20, 11L, Role.DOCTOR, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("FORBIDDEN_EMR_ACCESS");
                });

        verify(systemAuditService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("FR-EMR-02 E2: Bệnh nhân chưa có hồ sơ bệnh án trả danh sách rỗng và không query prescriptions")
    void getPatientMedicalRecords_emptyHistory_returnsEmptyPage() {
        when(patientRepository.findByUserId(20L)).thenReturn(Optional.of(patientX));
        when(medicalRecordRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        PageResponse<MedicalRecordResponse> response = medicalRecordService.getPatientMedicalRecords(
                200L, null, null, 0, 20, 20L, Role.PATIENT, "127.0.0.1"
        );

        assertThat(response.content()).isEmpty();
        assertThat(response.totalElements()).isZero();
        verify(prescriptionRepository, never()).findByMedicalRecordIdInOrderByMedicalRecordIdAscIdAsc(any());
    }

    @Test
    @DisplayName("Validation: fromDate > toDate trả 400 INVALID_DATE_RANGE, phân trang sai trả 400 INVALID_PAGINATION")
    void getPatientMedicalRecords_invalidParams_throwsBadRequest() {
        assertThatThrownBy(() -> medicalRecordService.getPatientMedicalRecords(
                200L, LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 20), 0, 20, 20L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_DATE_RANGE");
                });

        assertThatThrownBy(() -> medicalRecordService.getPatientMedicalRecords(
                200L, null, null, -1, 20, 20L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_PAGINATION"));

        assertThatThrownBy(() -> medicalRecordService.getPatientMedicalRecords(
                200L, null, null, 0, 101, 20L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_PAGINATION"));
    }

    @Test
    @DisplayName("Bác sĩ tra cứu patientId không tồn tại trả 404 ResourceNotFoundException")
    void getPatientMedicalRecords_doctorNonExistentPatient_throwsNotFound() {
        when(doctorRepository.findWithDetailsByUserId(10L)).thenReturn(Optional.of(assignedDoctor));
        when(patientRepository.existsById(9999L)).thenReturn(false);

        assertThatThrownBy(() -> medicalRecordService.getPatientMedicalRecords(
                9999L, null, null, 0, 20, 10L, Role.DOCTOR, "127.0.0.1"
        ))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("GET /appointments/{id}/medical-record: Bác sĩ phụ trách xem được và ghi audit VIEW_MEDICAL_RECORD")
    void getMedicalRecordByAppointmentId_doctorAuthorized_succeedsAndAudits() {
        MedicalRecord record = buildRecord(301L, 3001L, "APT-001", LocalDate.of(2026, 12, 24), "Viêm họng");
        when(appointmentRepository.findWithDetailsById(3001L)).thenReturn(Optional.of(record.getAppointment()));
        when(doctorRepository.findWithDetailsByUserId(10L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.existsByPatientIdAndDoctorIdAndStatusIn(eq(200L), eq(100L), anyCollection())).thenReturn(true);
        when(medicalRecordRepository.findWithDetailsByAppointmentId(3001L)).thenReturn(Optional.of(record));
        when(prescriptionRepository.findByMedicalRecordIdOrderByIdAsc(301L)).thenReturn(List.of());

        MedicalRecordResponse response = medicalRecordService.getMedicalRecordByAppointmentId(
                3001L, 10L, Role.DOCTOR, "10.0.0.1"
        );

        assertThat(response.id()).isEqualTo(301L);
        assertThat(response.diagnosis()).isEqualTo("Viêm họng");
        verify(systemAuditService).record(
                eq(doctorUser),
                eq("VIEW_MEDICAL_RECORD"),
                eq("MEDICAL_RECORD"),
                eq("301"),
                eq("10.0.0.1"),
                contains("appointmentCode=APT-001")
        );
    }

    @Test
    @DisplayName("GET /appointments/{id}/medical-record: Chặn bệnh nhân khác và Lễ tân (403), chưa có hồ sơ trả 404")
    void getMedicalRecordByAppointmentId_forbiddenAndNotFoundCases() {
        MedicalRecord record = buildRecord(301L, 3001L, "APT-001", LocalDate.of(2026, 12, 24), "Viêm họng");
        when(appointmentRepository.findWithDetailsById(3001L)).thenReturn(Optional.of(record.getAppointment()));
        when(patientRepository.findByUserId(21L)).thenReturn(Optional.of(patientY));

        assertThatThrownBy(() -> medicalRecordService.getMedicalRecordByAppointmentId(
                3001L, 21L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> medicalRecordService.getMedicalRecordByAppointmentId(
                3001L, 99L, Role.RECEPTIONIST, "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        when(patientRepository.findByUserId(20L)).thenReturn(Optional.of(patientX));
        when(medicalRecordRepository.findWithDetailsByAppointmentId(3001L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> medicalRecordService.getMedicalRecordByAppointmentId(
                3001L, 20L, Role.PATIENT, "127.0.0.1"
        ))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("T24 [BR-18 biên]: Bệnh nhân xem EMR khi buổi khám đang CHECKED_IN (chưa COMPLETED) -> 404; Bác sĩ từng lập EMR xem lại được")
    void getMedicalRecord_patientCannotViewDraftCheckedInAndDoctorWithPastRecordAuthorized() {
        MedicalRecord draftRecord = buildRecord(305L, 3005L, "APT-005", LocalDate.of(2026, 12, 24), "Chẩn đoán nháp");
        draftRecord.getAppointment().setStatus(AppointmentStatus.CHECKED_IN);
        draftRecord.getAppointment().setCompletedAt(null);

        when(appointmentRepository.findWithDetailsById(3005L)).thenReturn(Optional.of(draftRecord.getAppointment()));
        when(patientRepository.findByUserId(20L)).thenReturn(Optional.of(patientX));

        // Bệnh nhân chưa được xem khi lịch chưa COMPLETED
        assertThatThrownBy(() -> medicalRecordService.getMedicalRecordByAppointmentId(3005L, 20L, Role.PATIENT, "127.0.0.1"))
                .isInstanceOf(ResourceNotFoundException.class);

        // Bác sĩ không còn lịch hẹn mới nhưng từng lập EMR cho bệnh nhân -> vẫn xem được lịch sử theo BR-18
        when(doctorRepository.findWithDetailsByUserId(10L)).thenReturn(Optional.of(assignedDoctor));
        when(patientRepository.existsById(200L)).thenReturn(true);
        when(appointmentRepository.existsByPatientIdAndDoctorIdAndStatusIn(eq(200L), eq(100L), anyCollection())).thenReturn(false);
        when(medicalRecordRepository.existsByPatientIdAndDoctorId(200L, 100L)).thenReturn(true);
        when(medicalRecordRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(draftRecord), PageRequest.of(0, 20), 1));
        when(prescriptionRepository.findByMedicalRecordIdInOrderByMedicalRecordIdAscIdAsc(List.of(305L)))
                .thenReturn(List.of());

        PageResponse<MedicalRecordResponse> history = medicalRecordService.getPatientMedicalRecords(
                200L, null, null, 0, 20, 10L, Role.DOCTOR, "127.0.0.1"
        );
        assertThat(history.totalElements()).isEqualTo(1);
    }

    private MedicalRecord buildRecord(Long recordId, Long appointmentId, String code, LocalDate visitDate, String diagnosis) {
        TimeSlot slot = TimeSlot.builder()
                .id(appointmentId + 1000)
                .doctor(assignedDoctor)
                .slotDate(visitDate)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .build();

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .appointmentCode(code)
                .patient(patientX)
                .doctor(assignedDoctor)
                .timeSlot(slot)
                .status(AppointmentStatus.COMPLETED)
                .completedAt(visitDate.atTime(10, 0))
                .build();

        return MedicalRecord.builder()
                .id(recordId)
                .appointment(appointment)
                .patient(patientX)
                .doctor(assignedDoctor)
                .visitDate(visitDate)
                .chiefComplaint("Triệu chứng lâm sàng khám ngày " + visitDate)
                .diagnosis(diagnosis)
                .createdAt(visitDate.atTime(9, 45))
                .updatedAt(visitDate.atTime(9, 45))
                .build();
    }
}
