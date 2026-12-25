package com.clinic.booking.service;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.dto.emr.AppendAddendumRequest;
import com.clinic.booking.dto.emr.MedicalRecordResponse;
import com.clinic.booking.dto.emr.PrescriptionItemRequest;
import com.clinic.booking.dto.emr.SaveMedicalRecordRequest;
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
import com.clinic.booking.event.MedicalRecordChangedEvent;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task T22 (F09): Unit tests cho MedicalRecordService (FR-EMR-01, BR-17, TC-13, TC-14).
 */
@ExtendWith(MockitoExtension.class)
class MedicalRecordServiceTest {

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
    private Doctor otherDoctor;
    private Patient patient;
    private TimeSlot timeSlot;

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
                .id(20L)
                .email("doctor.a@clinic.vn")
                .fullName("BS. Nguyễn Văn A")
                .role(Role.DOCTOR)
                .build();

        assignedDoctor = Doctor.builder()
                .id(200L)
                .user(doctorUser)
                .specialty(specialty)
                .build();

        User otherDoctorUser = User.builder()
                .id(21L)
                .email("doctor.b@clinic.vn")
                .fullName("BS. Trần Văn B")
                .role(Role.DOCTOR)
                .build();

        otherDoctor = Doctor.builder()
                .id(201L)
                .user(otherDoctorUser)
                .specialty(specialty)
                .build();

        patient = Patient.builder()
                .id(300L)
                .patientCode("PT-0001")
                .fullName("Nguyễn Thị X")
                .build();

        timeSlot = TimeSlot.builder()
                .id(400L)
                .slotDate(LocalDate.of(2026, 12, 24))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .build();
    }

    @Test
    @DisplayName("FR-EMR-01 AC-1 / TC-13: Bác sĩ phụ trách tạo bệnh án + 2 thuốc cho lịch CHECKED_IN thành công")
    void createMedicalRecord_checkedInWithTwoPrescriptions_succeeds() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.CHECKED_IN, null);
        SaveMedicalRecordRequest request = buildSampleRequest(
                "Đau rát họng và sốt nhẹ 2 ngày",
                "Viêm họng cấp",
                LocalDate.of(2026, 12, 31),
                List.of(
                        new PrescriptionItemRequest("Paracetamol 500mg", "1 viên", "2 lần/ngày", 5, "Uống sau ăn"),
                        new PrescriptionItemRequest("Amoxicillin 500mg", "1 viên", "3 lần/ngày", 7, "Uống đủ liều")
                )
        );

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.existsByAppointmentId(10L)).thenReturn(false);
        when(medicalRecordRepository.saveAndFlush(any(MedicalRecord.class))).thenAnswer(inv -> {
            MedicalRecord r = inv.getArgument(0);
            r.setId(500L);
            return r;
        });
        when(prescriptionRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<Prescription> list = inv.getArgument(0);
            long id = 1L;
            for (Prescription p : list) {
                p.setId(id++);
            }
            return list;
        });

        MedicalRecordResponse response = medicalRecordService.createMedicalRecord(10L, request, 20L, "127.0.0.1");

        assertThat(response.id()).isEqualTo(500L);
        assertThat(response.appointmentId()).isEqualTo(10L);
        assertThat(response.diagnosis()).isEqualTo("Viêm họng cấp");
        assertThat(response.isLockedAfter24h()).isFalse();
        assertThat(response.prescriptions()).hasSize(2);
        assertThat(response.prescriptions().get(0).medicineName()).isEqualTo("Paracetamol 500mg");
        assertThat(response.prescriptions().get(1).medicineName()).isEqualTo("Amoxicillin 500mg");

        ArgumentCaptor<MedicalRecordChangedEvent> eventCaptor = ArgumentCaptor.forClass(MedicalRecordChangedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().patientId()).isEqualTo(300L);
        assertThat(eventCaptor.getValue().changeType()).isEqualTo("CREATED");

        verify(systemAuditService).record(eq(doctorUser), eq("CREATE_MEDICAL_RECORD"), eq("MEDICAL_RECORD"),
                eq("500"), eq("127.0.0.1"), any());
    }

    @Test
    @DisplayName("FR-EMR-01: Tạo bệnh án không kê đơn thuốc (prescriptions null) vẫn thành công")
    void createMedicalRecord_withoutPrescriptions_succeeds() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.CHECKED_IN, null);
        SaveMedicalRecordRequest request = buildSampleRequest(
                "Khám sức khỏe định kỳ tổng quát",
                "Sức khỏe bình thường",
                null,
                null
        );

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.existsByAppointmentId(10L)).thenReturn(false);
        when(medicalRecordRepository.saveAndFlush(any(MedicalRecord.class))).thenAnswer(inv -> {
            MedicalRecord r = inv.getArgument(0);
            r.setId(501L);
            return r;
        });

        MedicalRecordResponse response = medicalRecordService.createMedicalRecord(10L, request, 20L, "127.0.0.1");

        assertThat(response.prescriptions()).isEmpty();
        verify(prescriptionRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("FR-EMR-01: Tạo bệnh án trùng lặp (1-1 appointment) trả về 409 Conflict")
    void createMedicalRecord_alreadyExists_throwsConflict() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.CHECKED_IN, null);
        SaveMedicalRecordRequest request = buildSampleRequest("Đau đầu nhiều ngày", "Đau nửa đầu", null, List.of());

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.existsByAppointmentId(10L)).thenReturn(true);

        assertThatThrownBy(() -> medicalRecordService.createMedicalRecord(10L, request, 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("MEDICAL_RECORD_ALREADY_EXISTS");
                });
    }

    @Test
    @DisplayName("FR-EMR-01 E1 / BR-17: Bác sĩ không phụ trách buổi khám bị chặn 403 Forbidden")
    void createMedicalRecord_byOtherDoctor_throwsForbidden() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.CHECKED_IN, null);
        SaveMedicalRecordRequest request = buildSampleRequest("Đau đầu nhiều ngày", "Đau nửa đầu", null, List.of());

        when(doctorRepository.findWithDetailsByUserId(21L)).thenReturn(Optional.of(otherDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> medicalRecordService.createMedicalRecord(10L, request, 21L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("FORBIDDEN_APPOINTMENT_ACCESS");
                });
    }

    @Test
    @DisplayName("BR-17: Không thể tạo bệnh án khi lịch khám đang CONFIRMED (chưa check-in)")
    void createMedicalRecord_whenConfirmed_throwsBadRequest() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.CONFIRMED, null);
        SaveMedicalRecordRequest request = buildSampleRequest("Đau đầu nhiều ngày", "Đau nửa đầu", null, List.of());

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));

        assertThatThrownBy(() -> medicalRecordService.createMedicalRecord(10L, request, 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_APPOINTMENT_STATUS");
                });
    }

    @Test
    @DisplayName("FR-EMR-01: Ngày hẹn tái khám <= ngày khám bị từ chối 400 Bad Request")
    void createMedicalRecord_followUpOnVisitDate_throwsBadRequest() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.CHECKED_IN, null);
        SaveMedicalRecordRequest request = buildSampleRequest(
                "Đau đầu nhiều ngày",
                "Đau nửa đầu",
                LocalDate.of(2026, 12, 24),
                List.of()
        );

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.existsByAppointmentId(10L)).thenReturn(false);

        assertThatThrownBy(() -> medicalRecordService.createMedicalRecord(10L, request, 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getErrorCode()).isEqualTo("INVALID_FOLLOW_UP_DATE");
                });
    }

    @Test
    @DisplayName("BR-17 (Biên 23h59p): Cập nhật hồ sơ bệnh án trong vòng 24 giờ sau COMPLETED thành công")
    void updateMedicalRecord_within24HoursOfCompletion_succeeds() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.COMPLETED, FIXED_NOW.minusHours(23).minusMinutes(59));
        MedicalRecord existing = buildExistingRecord(500L, appointment);

        SaveMedicalRecordRequest request = buildSampleRequest(
                "Đau họng và ho khan 3 ngày",
                "Viêm họng cấp kèm viêm phế quản nhẹ",
                LocalDate.of(2026, 12, 30),
                List.of(new PrescriptionItemRequest("Acetylcysteine 200mg", "1 gói", "2 lần/ngày", 5, "Pha nước ấm"))
        );

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.findByAppointmentId(10L)).thenReturn(Optional.of(existing));
        when(medicalRecordRepository.saveAndFlush(any(MedicalRecord.class))).thenAnswer(inv -> inv.getArgument(0));
        when(prescriptionRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        MedicalRecordResponse response = medicalRecordService.updateMedicalRecord(10L, request, 20L, "127.0.0.1");

        assertThat(response.diagnosis()).isEqualTo("Viêm họng cấp kèm viêm phế quản nhẹ");
        assertThat(response.isLockedAfter24h()).isFalse();
        assertThat(response.prescriptions()).hasSize(1);
        verify(prescriptionRepository).deleteByMedicalRecordId(500L);
        verify(prescriptionRepository).flush();
        verify(eventPublisher).publishEvent(any(MedicalRecordChangedEvent.class));
    }

    @Test
    @DisplayName("BR-17 (Biên đúng 24h00p): Cập nhật tại thời điểm đúng 24 giờ sau COMPLETED vẫn được phép")
    void updateMedicalRecord_atExact24Hours_succeeds() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.COMPLETED, FIXED_NOW.minusHours(24));
        MedicalRecord existing = buildExistingRecord(500L, appointment);
        SaveMedicalRecordRequest request = buildSampleRequest("Triệu chứng cập nhật", "Chẩn đoán cập nhật", null, List.of());

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.findByAppointmentId(10L)).thenReturn(Optional.of(existing));
        when(medicalRecordRepository.saveAndFlush(any(MedicalRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        MedicalRecordResponse response = medicalRecordService.updateMedicalRecord(10L, request, 20L, "127.0.0.1");

        assertThat(response.isLockedAfter24h()).isFalse();
        assertThat(response.diagnosis()).isEqualTo("Chẩn đoán cập nhật");
    }

    @Test
    @DisplayName("FR-EMR-01 AC-2 / TC-14 / BR-17: Cập nhật sau 24 giờ (26 giờ sau COMPLETED) bị khóa 403 Forbidden")
    void updateMedicalRecord_after24HoursOfCompletion_throwsForbiddenLocked() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.COMPLETED, FIXED_NOW.minusHours(26));
        MedicalRecord existing = buildExistingRecord(500L, appointment);
        SaveMedicalRecordRequest request = buildSampleRequest("Triệu chứng mới", "Chẩn đoán mới", null, List.of());

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.findByAppointmentId(10L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> medicalRecordService.updateMedicalRecord(10L, request, 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("MEDICAL_RECORD_LOCKED_AFTER_24H");
                });

        verify(medicalRecordRepository, never()).save(any());
        verify(prescriptionRepository, never()).deleteByMedicalRecordId(any());
    }

    @Test
    @DisplayName("FR-EMR-01 A1 / TC-14: Sau 24 giờ khóa vẫn được thêm Addendum kèm dấu thời gian, giữ nguyên chẩn đoán gốc")
    void appendAddendum_after24Hours_appendsWithTimestampAndPreservesOriginal() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.COMPLETED, FIXED_NOW.minusHours(48));
        MedicalRecord existing = buildExistingRecord(500L, appointment);
        existing.setAddendumNotes("[23/12/2026 10:00] Bổ sung kết quả xét nghiệm máu.");

        Prescription existingPrescription = Prescription.builder()
                .id(1L)
                .medicalRecord(existing)
                .medicineName("Paracetamol 500mg")
                .dosage("1 viên")
                .frequency("2 lần/ngày")
                .durationDays(5)
                .build();

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.findByAppointmentId(10L)).thenReturn(Optional.of(existing));
        when(medicalRecordRepository.saveAndFlush(any(MedicalRecord.class))).thenAnswer(inv -> inv.getArgument(0));
        when(prescriptionRepository.findByMedicalRecordIdOrderByIdAsc(500L)).thenReturn(List.of(existingPrescription));

        MedicalRecordResponse response = medicalRecordService.appendAddendum(
                10L,
                new AppendAddendumRequest("Bệnh nhân phản hồi hết sốt sau 2 ngày dùng thuốc."),
                20L,
                "127.0.0.1"
        );

        assertThat(response.isLockedAfter24h()).isTrue();
        assertThat(response.diagnosis()).isEqualTo("Viêm họng cấp");
        assertThat(response.prescriptions()).hasSize(1);
        assertThat(response.addendumNotes()).isEqualTo(
                "[23/12/2026 10:00] Bổ sung kết quả xét nghiệm máu.\n"
                        + "[24/12/2026 15:00] Bệnh nhân phản hồi hết sốt sau 2 ngày dùng thuốc."
        );

        ArgumentCaptor<MedicalRecordChangedEvent> eventCaptor = ArgumentCaptor.forClass(MedicalRecordChangedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().changeType()).isEqualTo("ADDENDUM_APPENDED");
    }

    @Test
    @DisplayName("Cập nhật bệnh án chưa tồn tại trả về 404 Not Found")
    void updateMedicalRecord_notFound_throwsResourceNotFound() {
        Appointment appointment = buildAppointment(10L, AppointmentStatus.CHECKED_IN, null);
        SaveMedicalRecordRequest request = buildSampleRequest("Đau đầu nhiều ngày", "Đau nửa đầu", null, List.of());

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(10L)).thenReturn(Optional.of(appointment));
        when(medicalRecordRepository.findByAppointmentId(10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> medicalRecordService.updateMedicalRecord(10L, request, 20L, "127.0.0.1"))
                .isInstanceOf(ResourceNotFoundException.class)
                .satisfies(ex -> assertThat(((ResourceNotFoundException) ex).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("Tài khoản không gắn hồ sơ bác sĩ trả về 403 Forbidden")
    void createMedicalRecord_missingDoctorProfile_throwsForbidden() {
        SaveMedicalRecordRequest request = buildSampleRequest("Đau đầu nhiều ngày", "Đau nửa đầu", null, List.of());
        when(doctorRepository.findWithDetailsByUserId(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> medicalRecordService.createMedicalRecord(10L, request, 999L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("DOCTOR_PROFILE_NOT_FOUND");
                });
    }

    @Test
    @DisplayName("T24 [BR-17 biên giây]: Đúng 24h00m01s sau COMPLETED khóa PUT (403); tạo EMR mới sau >24h cũng bị khóa; Race DB 1-1 trả 409")
    void emrBoundaries_exact24hPlus1sLock_createAfter24h_andConcurrentDuplicate409() {
        Appointment apt24hPlus1s = buildAppointment(11L, AppointmentStatus.COMPLETED, FIXED_NOW.minusHours(24).minusSeconds(1));
        assertThat(medicalRecordService.isLockedAfter24Hours(apt24hPlus1s, FIXED_NOW)).isTrue();
        assertThat(medicalRecordService.isLockedAfter24Hours(
                buildAppointment(12L, AppointmentStatus.COMPLETED, FIXED_NOW.minusHours(24)), FIXED_NOW)).isFalse();

        MedicalRecord existing = buildExistingRecord(501L, apt24hPlus1s);
        SaveMedicalRecordRequest req = buildSampleRequest("Triệu chứng đầy đủ", "Chẩn đoán mới", null, List.of());

        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(11L)).thenReturn(Optional.of(apt24hPlus1s));
        when(medicalRecordRepository.findByAppointmentId(11L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> medicalRecordService.updateMedicalRecord(11L, req, 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(be.getErrorCode()).isEqualTo("MEDICAL_RECORD_LOCKED_AFTER_24H");
                });

        // Tạo mới sau > 24h COMPLETED cũng bị chặn 403
        assertThatThrownBy(() -> medicalRecordService.createMedicalRecord(11L, req, 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("MEDICAL_RECORD_LOCKED_AFTER_24H"));

        // Race condition khi 2 request tạo EMR đồng thời chạm UNIQUE(appointment_id) -> 409 MEDICAL_RECORD_ALREADY_EXISTS
        Appointment checkedInApt = buildAppointment(13L, AppointmentStatus.CHECKED_IN, null);
        when(appointmentRepository.findWithDetailsById(13L)).thenReturn(Optional.of(checkedInApt));
        when(medicalRecordRepository.existsByAppointmentId(13L)).thenReturn(false);
        when(medicalRecordRepository.saveAndFlush(any(MedicalRecord.class)))
                .thenThrow(new DataIntegrityViolationException("unique violation on appointment_id"));

        assertThatThrownBy(() -> medicalRecordService.createMedicalRecord(13L, req, 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(be.getErrorCode()).isEqualTo("MEDICAL_RECORD_ALREADY_EXISTS");
                });
    }

    @Test
    @DisplayName("T24 [FR-EMR-01 biên]: followUpDate quá khứ bị chặn; appendAddendum chặn bác sĩ khác, trạng thái CONFIRMED và nội dung < 5 ký tự")
    void emrBoundaries_followUpPastAndAddendumGuards() {
        Appointment checkedInApt = buildAppointment(14L, AppointmentStatus.CHECKED_IN, null);
        when(doctorRepository.findWithDetailsByUserId(20L)).thenReturn(Optional.of(assignedDoctor));
        when(appointmentRepository.findWithDetailsById(14L)).thenReturn(Optional.of(checkedInApt));
        when(medicalRecordRepository.existsByAppointmentId(14L)).thenReturn(false);

        SaveMedicalRecordRequest pastFollowUp = buildSampleRequest(
                "Đau đầu nhiều ngày", "Đau nửa đầu", LocalDate.of(2026, 12, 23), List.of()
        );
        assertThatThrownBy(() -> medicalRecordService.createMedicalRecord(14L, pastFollowUp, 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_FOLLOW_UP_DATE"));

        // appendAddendum với trạng thái CONFIRMED -> 400 INVALID_APPOINTMENT_STATUS
        Appointment confirmedApt = buildAppointment(15L, AppointmentStatus.CONFIRMED, null);
        when(appointmentRepository.findWithDetailsById(15L)).thenReturn(Optional.of(confirmedApt));
        assertThatThrownBy(() -> medicalRecordService.appendAddendum(15L, new AppendAddendumRequest("Ghi chú bổ sung hợp lệ"), 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("INVALID_APPOINTMENT_STATUS"));

        // appendAddendum bởi bác sĩ khác -> 403 FORBIDDEN_APPOINTMENT_ACCESS
        when(doctorRepository.findWithDetailsByUserId(21L)).thenReturn(Optional.of(otherDoctor));
        assertThatThrownBy(() -> medicalRecordService.appendAddendum(14L, new AppendAddendumRequest("Ghi chú bổ sung hợp lệ"), 21L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("FORBIDDEN_APPOINTMENT_ACCESS"));

        // appendAddendum sau trim < 5 ký tự -> 400 VALIDATION_ERROR
        MedicalRecord existing = buildExistingRecord(502L, checkedInApt);
        when(medicalRecordRepository.findByAppointmentId(14L)).thenReturn(Optional.of(existing));
        assertThatThrownBy(() -> medicalRecordService.appendAddendum(14L, new AppendAddendumRequest("  abc  "), 20L, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("VALIDATION_ERROR"));
    }

    private Appointment buildAppointment(Long id, AppointmentStatus status, LocalDateTime completedAt) {
        return Appointment.builder()
                .id(id)
                .appointmentCode("APT-20261224-001")
                .patient(patient)
                .doctor(assignedDoctor)
                .timeSlot(timeSlot)
                .status(status)
                .completedAt(completedAt)
                .build();
    }

    private MedicalRecord buildExistingRecord(Long id, Appointment appointment) {
        return MedicalRecord.builder()
                .id(id)
                .appointment(appointment)
                .patient(patient)
                .doctor(assignedDoctor)
                .visitDate(LocalDate.of(2026, 12, 24))
                .chiefComplaint("Đau họng 2 ngày")
                .diagnosis("Viêm họng cấp")
                .createdAt(FIXED_NOW.minusHours(26))
                .updatedAt(FIXED_NOW.minusHours(26))
                .build();
    }

    private SaveMedicalRecordRequest buildSampleRequest(
            String chiefComplaint,
            String diagnosis,
            LocalDate followUpDate,
            List<PrescriptionItemRequest> prescriptions
    ) {
        return new SaveMedicalRecordRequest(
                chiefComplaint,
                "HA: 120/80 mmHg, Mạch: 78 l/p, Nhiệt độ: 37.5°C",
                diagnosis,
                "J02.9",
                "CRP bình thường",
                "Uống nhiều nước ấm, nghỉ ngơi",
                followUpDate,
                prescriptions
        );
    }
}
