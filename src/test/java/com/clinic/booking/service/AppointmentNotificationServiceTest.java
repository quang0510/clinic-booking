package com.clinic.booking.service;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.Notification;
import com.clinic.booking.entity.NotificationEmailStatus;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Task T24 (F07/F08): Unit tests cho AppointmentNotificationService —
 * kiểm chứng toàn bộ 8 sự kiện thông báo BOK/APT, khách walk-in (user == null),
 * và cơ chế fallback email an toàn (FR-NOT-01 AC-2 / E1).
 */
@ExtendWith(MockitoExtension.class)
class AppointmentNotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;

    @Mock
    private JavaMailSender mailSender;

    private AppointmentNotificationService service;

    private User patientUser;
    private Patient patient;
    private User doctorUser;
    private Doctor doctor;
    private TimeSlot slot;

    @BeforeEach
    void setUp() {
        service = new AppointmentNotificationService(notificationRepository, mailSenderProvider);
        ReflectionTestUtils.setField(service, "fromAddress", "no-reply@clinic.local");
        ReflectionTestUtils.setField(service, "mailEnabled", false);

        patientUser = User.builder()
                .id(10L)
                .email("patient@clinic.local")
                .fullName("Nguyễn Văn Bệnh Nhân")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        patient = Patient.builder()
                .id(100L)
                .user(patientUser)
                .patientCode("PAT-20261225-0001")
                .fullName("Nguyễn Văn Bệnh Nhân")
                .phone("0912345678")
                .build();

        Specialty specialty = Specialty.builder()
                .id(1L)
                .code("CARDIO")
                .name("Nội Tim mạch")
                .isActive(true)
                .build();

        doctorUser = User.builder()
                .id(20L)
                .email("doctor@clinic.local")
                .fullName("Trần Minh Quân")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();

        doctor = Doctor.builder()
                .id(200L)
                .user(doctorUser)
                .specialty(specialty)
                .title("ThS.BS")
                .roomNumber("P.201")
                .build();

        slot = TimeSlot.builder()
                .id(300L)
                .doctor(doctor)
                .slotDate(LocalDate.of(2026, 12, 26))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .build();
    }

    @Test
    @DisplayName("FR-BOK-01 & FR-NOT-01: Đặt lịch PENDING gửi email thành công -> lưu APPOINTMENT_CREATED với emailStatus=SENT")
    void notifyAppointmentCreated_pendingWithMailEnabled_savesCreatedAndMarksSent() {
        ReflectionTestUtils.setField(service, "mailEnabled", true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        Appointment apt = buildAppointment(AppointmentStatus.PENDING, patient);
        service.notifyAppointmentCreated(apt);

        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());

        Notification saved = captor.getValue();
        assertThat(saved.getUser()).isEqualTo(patientUser);
        assertThat(saved.getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_CREATED);
        assertThat(saved.getTitle()).contains("APT-20261226-0001");
        assertThat(saved.getMessage())
                .contains("ThS.BS Trần Minh Quân")
                .contains("Nội Tim mạch")
                .contains("P.201")
                .contains("09:00 - 09:30")
                .contains("26/12/2026")
                .contains("PENDING");
        assertThat(saved.getIsRead()).isFalse();
        assertThat(saved.getEmailStatus()).isEqualTo(NotificationEmailStatus.SENT);
    }

    @Test
    @DisplayName("FR-BOK-01 A1: Đặt lịch CONFIRMED (Lễ tân đặt hộ) -> lưu APPOINTMENT_CONFIRMED; khách walk-in (user=null) bỏ qua an toàn")
    void notifyAppointmentCreated_confirmedAndWalkInSafety() {
        Appointment confirmedApt = buildAppointment(AppointmentStatus.CONFIRMED, patient);
        service.notifyAppointmentCreated(confirmedApt);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue().getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_CONFIRMED);
        assertThat(captor.getValue().getEmailStatus()).isEqualTo(NotificationEmailStatus.SKIPPED);

        // Khách walk-in chưa có tài khoản -> không lưu notification và không ném ngoại lệ
        Patient walkIn = Patient.builder()
                .id(101L)
                .user(null)
                .patientCode("PAT-WALK-001")
                .fullName("Khách vãng lai")
                .phone("0988111222")
                .build();
        service.notifyAppointmentCreated(buildAppointment(AppointmentStatus.CONFIRMED, walkIn));
        service.notifyAppointmentCreated(null);

        verify(notificationRepository, times(1)).save(any(Notification.class));
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    @DisplayName("FR-BOK-03: Hủy lịch từ CONFIRMED thông báo cả Bệnh nhân và Bác sĩ; hủy từ PENDING chỉ thông báo Bệnh nhân")
    void notifyAppointmentCancelled_notifiesDoctorOnlyWhenPreviouslyConfirmed() {
        Appointment apt = buildAppointment(AppointmentStatus.CANCELLED, patient);
        apt.setCancelReason("Bận công việc đột xuất");

        service.notifyAppointmentCancelled(apt, AppointmentStatus.CONFIRMED, Role.PATIENT);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(2)).save(captor.capture());
        List<Notification> saved = captor.getAllValues();

        assertThat(saved.get(0).getUser()).isEqualTo(patientUser);
        assertThat(saved.get(0).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_CANCELLED);
        assertThat(saved.get(0).getMessage()).contains("Bận công việc đột xuất").contains("Bệnh nhân");

        assertThat(saved.get(1).getUser()).isEqualTo(doctorUser);
        assertThat(saved.get(1).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_CANCELLED);
        assertThat(saved.get(1).getEmailStatus()).isEqualTo(NotificationEmailStatus.SKIPPED);

        // Hủy từ PENDING -> chỉ thêm đúng 1 bản ghi cho bệnh nhân
        service.notifyAppointmentCancelled(apt, AppointmentStatus.PENDING, Role.RECEPTIONIST);
        verify(notificationRepository, times(3)).save(any(Notification.class));
    }

    @Test
    @DisplayName("FR-BOK-04: Đổi lịch từ CONFIRMED thông báo Bệnh nhân (ghi đủ giờ cũ/mới) và Bác sĩ cũ; từ PENDING không thông báo Bác sĩ cũ")
    void notifyAppointmentRescheduled_notifiesPatientAndOldDoctorWhenPreviouslyConfirmed() {
        TimeSlot newSlot = TimeSlot.builder()
                .id(301L)
                .doctor(doctor)
                .slotDate(LocalDate.of(2026, 12, 27))
                .startTime(LocalTime.of(14, 0))
                .endTime(LocalTime.of(14, 30))
                .build();
        Appointment apt = buildAppointment(AppointmentStatus.CONFIRMED, patient);
        apt.setTimeSlot(newSlot);

        service.notifyAppointmentRescheduled(
                apt, slot, doctor, AppointmentStatus.CONFIRMED, Role.PATIENT, "Đổi sang chiều chủ nhật"
        );

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(2)).save(captor.capture());
        Notification patientNotice = captor.getAllValues().get(0);
        Notification doctorNotice = captor.getAllValues().get(1);

        assertThat(patientNotice.getUser()).isEqualTo(patientUser);
        assertThat(patientNotice.getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_RESCHEDULED);
        assertThat(patientNotice.getMessage())
                .contains("09:00 - 09:30 ngày 26/12/2026")
                .contains("14:00 - 14:30 ngày 27/12/2026")
                .contains("Đổi sang chiều chủ nhật")
                .contains("CONFIRMED");

        assertThat(doctorNotice.getUser()).isEqualTo(doctorUser);
        assertThat(doctorNotice.getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_RESCHEDULED);

        // Khi trạng thái cũ là PENDING -> chỉ gửi cho bệnh nhân (tổng số lần gọi tăng thêm 1 thành 3)
        apt.setStatus(AppointmentStatus.PENDING);
        service.notifyAppointmentRescheduled(apt, slot, doctor, AppointmentStatus.PENDING, Role.RECEPTIONIST, null);
        verify(notificationRepository, times(3)).save(any(Notification.class));
    }

    @Test
    @DisplayName("FR-APT-01/02/03: Xác nhận, Từ chối, Check-in (thường & trễ), Hoàn thành và No-show (thủ công & tự động)")
    void lifecycleNotifications_populateCorrectTypesRecipientsAndContent() {
        Appointment apt = buildAppointment(AppointmentStatus.CONFIRMED, patient);
        apt.setRejectReason("Chuyên khoa không phù hợp");
        apt.setQueueNumber(3);

        service.notifyAppointmentConfirmed(apt);
        service.notifyAppointmentRejected(apt);
        service.notifyAppointmentCheckedIn(apt, true);
        service.notifyAppointmentCompleted(apt);
        service.notifyAppointmentNoShow(apt, true);
        service.notifyAppointmentNoShow(apt, false);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(6)).save(captor.capture());
        List<Notification> saved = captor.getAllValues();

        assertThat(saved.get(0).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_CONFIRMED);
        assertThat(saved.get(0).getUser()).isEqualTo(patientUser);

        assertThat(saved.get(1).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_REJECTED);
        assertThat(saved.get(1).getMessage()).contains("Chuyên khoa không phù hợp");

        assertThat(saved.get(2).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_CHECKED_IN);
        assertThat(saved.get(2).getUser()).isEqualTo(doctorUser);
        assertThat(saved.get(2).getTitle()).contains("STT #3");
        assertThat(saved.get(2).getMessage()).contains("(check-in trễ)");

        assertThat(saved.get(3).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_COMPLETED);
        assertThat(saved.get(3).getUser()).isEqualTo(patientUser);

        assertThat(saved.get(4).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_NO_SHOW);
        assertThat(saved.get(4).getMessage()).contains("tự động").contains("30 phút");

        assertThat(saved.get(5).getType()).isEqualTo(AppointmentNotificationService.TYPE_APPOINTMENT_NO_SHOW);
        assertThat(saved.get(5).getMessage()).contains("Lễ tân");
    }

    @Test
    @DisplayName("FR-NOT-01 AC-2 / E1: SMTP lỗi -> lưu In-app với emailStatus=FAILED mà không làm gián đoạn giao dịch chính")
    void smtpFailureAndMissingMailSender_gracefulDegradation() {
        ReflectionTestUtils.setField(service, "mailEnabled", true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        doThrow(new MailSendException("SMTP timeout")).when(mailSender).send(any(SimpleMailMessage.class));

        Appointment apt = buildAppointment(AppointmentStatus.CONFIRMED, patient);
        service.notifyAppointmentConfirmed(apt);

        // Khi JavaMailSender chưa được cấu hình hoặc email rỗng -> SKIPPED
        when(mailSenderProvider.getIfAvailable()).thenReturn(null);
        service.notifyAppointmentCompleted(apt);

        patientUser.setEmail("   ");
        service.notifyAppointmentNoShow(apt, false);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(3)).save(captor.capture());
        List<Notification> saved = captor.getAllValues();
        assertThat(saved.get(0).getEmailStatus()).isEqualTo(NotificationEmailStatus.FAILED);
        assertThat(saved.get(1).getEmailStatus()).isEqualTo(NotificationEmailStatus.SKIPPED);
        assertThat(saved.get(2).getEmailStatus()).isEqualTo(NotificationEmailStatus.SKIPPED);
    }

    private Appointment buildAppointment(AppointmentStatus status, Patient targetPatient) {
        return Appointment.builder()
                .id(500L)
                .appointmentCode("APT-20261226-0001")
                .patient(targetPatient)
                .doctor(doctor)
                .timeSlot(slot)
                .status(status)
                .build();
    }
}
