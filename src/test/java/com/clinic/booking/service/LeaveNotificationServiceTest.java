package com.clinic.booking.service;

import com.clinic.booking.dto.leave.AffectedAppointmentAction;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorLeave;
import com.clinic.booking.entity.LeaveStatus;
import com.clinic.booking.entity.LeaveType;
import com.clinic.booking.entity.Notification;
import com.clinic.booking.entity.NotificationEmailStatus;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.NotificationRepository;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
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
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveNotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;

    @Mock
    private JavaMailSender mailSender;

    private LeaveNotificationService service;

    @BeforeEach
    void setUp() {
        service = new LeaveNotificationService(notificationRepository, userRepository, mailSenderProvider);
        ReflectionTestUtils.setField(service, "fromAddress", "no-reply@clinic.local");
        ReflectionTestUtils.setField(service, "mailEnabled", false);
    }

    @Test
    void notifyAffectedAppointments_doesNothingWhenNoAffectedAppointments_frSch02A1() {
        DoctorLeave leave = sampleLeave();

        service.notifyAffectedAppointments(leave, List.of(), AffectedAppointmentAction.MARK_REQUIRES_RESCHEDULE);
        service.notifyAffectedAppointments(leave, null, AffectedAppointmentAction.CANCEL_APPOINTMENTS);

        verify(userRepository, never()).findByRoleAndStatus(any(), any());
        verify(notificationRepository, never()).saveAll(anyList());
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void notifyAffectedAppointments_markRequiresRescheduleWithMailEnabled_sendsAndSavesForPatientsAndReceptionists() {
        ReflectionTestUtils.setField(service, "mailEnabled", true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        DoctorLeave leave = sampleLeave();
        Appointment apt1 = sampleAppointment(201L, "APT-20261221-0001", samplePatientUser(11L, "pt1@clinic.local", "Bệnh nhân 1"));
        Appointment apt2 = sampleAppointment(202L, "APT-20261221-0002", samplePatientUser(12L, "pt2@clinic.local", "Bệnh nhân 2"));
        User reception1 = User.builder()
                .id(21L).email("rc1@clinic.local").fullName("Lễ tân 1")
                .role(Role.RECEPTIONIST).status(UserStatus.ACTIVE).build();
        User reception2 = User.builder()
                .id(22L).email("rc2@clinic.local").fullName("Lễ tân 2")
                .role(Role.RECEPTIONIST).status(UserStatus.ACTIVE).build();

        when(userRepository.findByRoleAndStatus(Role.RECEPTIONIST, UserStatus.ACTIVE))
                .thenReturn(List.of(reception1, reception2));

        service.notifyAffectedAppointments(leave, List.of(apt1, apt2), AffectedAppointmentAction.MARK_REQUIRES_RESCHEDULE);

        // 2 patients + 2 receptionists = 4 emails sent
        verify(mailSender, times(4)).send(any(SimpleMailMessage.class));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());

        List<Notification> saved = captor.getValue();
        assertThat(saved).hasSize(4);
        assertThat(saved).allMatch(n -> Boolean.FALSE.equals(n.getIsRead()));
        assertThat(saved).allMatch(n -> n.getEmailStatus() == NotificationEmailStatus.SENT);

        List<Notification> patientNotifs = saved.stream()
                .filter(n -> LeaveNotificationService.TYPE_DOCTOR_LEAVE_AFFECTED.equals(n.getType()))
                .toList();
        assertThat(patientNotifs).hasSize(2);
        assertThat(patientNotifs.get(0).getTitle()).contains("Cần đổi lịch khám APT-20261221-0001");
        assertThat(patientNotifs.get(0).getMessage())
                .contains("BS.CKI BS. Nguyễn Văn A")
                .contains("13:30 - 14:00")
                .contains("21/12/2026")
                .contains("đánh dấu cần đổi lịch");

        List<Notification> receptionNotifs = saved.stream()
                .filter(n -> LeaveNotificationService.TYPE_DOCTOR_LEAVE_RECEPTION_ALERT.equals(n.getType()))
                .toList();
        assertThat(receptionNotifs).hasSize(2);
        assertThat(receptionNotifs.get(0).getTitle()).contains("Cảnh báo BR-13: 2 lịch hẹn");
        assertThat(receptionNotifs.get(0).getMessage())
                .contains("APT-20261221-0001, APT-20261221-0002")
                .contains("requires_reschedule = true");
    }

    @Test
    void notifyAffectedAppointments_cancelAction_usesCancelTitleAndGuidance() {
        DoctorLeave leave = sampleLeave();
        Appointment apt = sampleAppointment(201L, "APT-20261221-0001", samplePatientUser(11L, "pt1@clinic.local", "Bệnh nhân 1"));
        User reception = User.builder()
                .id(21L).email("rc1@clinic.local").fullName("Lễ tân 1")
                .role(Role.RECEPTIONIST).status(UserStatus.ACTIVE).build();
        when(userRepository.findByRoleAndStatus(Role.RECEPTIONIST, UserStatus.ACTIVE)).thenReturn(List.of(reception));

        service.notifyAffectedAppointments(leave, List.of(apt), AffectedAppointmentAction.CANCEL_APPOINTMENTS);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());

        List<Notification> saved = captor.getValue();
        assertThat(saved).hasSize(2);
        assertThat(saved.get(0).getTitle()).contains("đã bị hủy do bác sĩ nghỉ đột xuất");
        assertThat(saved.get(0).getMessage()).contains("hủy tự động");
        assertThat(saved.get(0).getEmailStatus()).isEqualTo(NotificationEmailStatus.SKIPPED);
        assertThat(saved.get(1).getMessage()).contains("Đã hủy tự động");
    }

    @Test
    void notifyAffectedAppointments_skipsWalkInPatientUser_butStillNotifiesActiveReceptionist() {
        DoctorLeave leave = sampleLeave();
        // Walk-in patient has user == null
        Appointment walkInApt = sampleAppointment(301L, "APT-20261221-WALK", null);
        User reception = User.builder()
                .id(21L).email("rc1@clinic.local").fullName("Lễ tân 1")
                .role(Role.RECEPTIONIST).status(UserStatus.ACTIVE).build();
        when(userRepository.findByRoleAndStatus(Role.RECEPTIONIST, UserStatus.ACTIVE)).thenReturn(List.of(reception));

        service.notifyAffectedAppointments(leave, List.of(walkInApt), AffectedAppointmentAction.MARK_REQUIRES_RESCHEDULE);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());

        List<Notification> saved = captor.getValue();
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getType()).isEqualTo(LeaveNotificationService.TYPE_DOCTOR_LEAVE_RECEPTION_ALERT);
        assertThat(saved.get(0).getUser()).isEqualTo(reception);
        assertThat(saved.get(0).getMessage()).contains("APT-20261221-WALK");
    }

    @Test
    void notifyAffectedAppointments_whenSmtpFails_marksEmailFailedWithoutAbortingInAppNotifications() {
        ReflectionTestUtils.setField(service, "mailEnabled", true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        doThrow(new MailSendException("SMTP connection refused")).when(mailSender).send(any(SimpleMailMessage.class));

        DoctorLeave leave = sampleLeave();
        Appointment apt = sampleAppointment(201L, "APT-20261221-0001", samplePatientUser(11L, "pt1@clinic.local", "Bệnh nhân 1"));
        when(userRepository.findByRoleAndStatus(Role.RECEPTIONIST, UserStatus.ACTIVE)).thenReturn(List.of());

        service.notifyAffectedAppointments(leave, List.of(apt), AffectedAppointmentAction.MARK_REQUIRES_RESCHEDULE);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());

        assertThat(captor.getValue()).hasSize(1);
        assertThat(captor.getValue().get(0).getEmailStatus()).isEqualTo(NotificationEmailStatus.FAILED);
    }

    @Test
    void notifyAffectedAppointments_whenMailSenderUnavailableOrEmailBlank_marksSkipped() {
        ReflectionTestUtils.setField(service, "mailEnabled", true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(null);

        DoctorLeave leave = sampleLeave();
        Appointment aptWithEmail = sampleAppointment(201L, "APT-20261221-0001", samplePatientUser(11L, "pt1@clinic.local", "Bệnh nhân 1"));
        Appointment aptBlankEmail = sampleAppointment(202L, "APT-20261221-0002", samplePatientUser(12L, "   ", "Bệnh nhân 2"));
        when(userRepository.findByRoleAndStatus(Role.RECEPTIONIST, UserStatus.ACTIVE)).thenReturn(List.of());

        service.notifyAffectedAppointments(leave, List.of(aptWithEmail, aptBlankEmail), AffectedAppointmentAction.MARK_REQUIRES_RESCHEDULE);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());

        assertThat(captor.getValue())
                .hasSize(2)
                .allMatch(n -> n.getEmailStatus() == NotificationEmailStatus.SKIPPED);
    }

    private DoctorLeave sampleLeave() {
        User doctorUser = User.builder()
                .id(100L).email("doc@clinic.local").fullName("BS. Nguyễn Văn A")
                .role(Role.DOCTOR).status(UserStatus.ACTIVE).build();
        Doctor doctor = Doctor.builder().id(10L).user(doctorUser).title("BS.CKI").build();
        return DoctorLeave.builder()
                .id(500L)
                .doctor(doctor)
                .leaveType(LeaveType.EMERGENCY)
                .startDateTime(LocalDateTime.of(2026, 12, 21, 13, 30))
                .endDateTime(LocalDateTime.of(2026, 12, 21, 17, 30))
                .reason("Bác sĩ có việc gia đình đột xuất")
                .status(LeaveStatus.APPROVED)
                .build();
    }

    private User samplePatientUser(Long id, String email, String fullName) {
        return User.builder()
                .id(id).email(email).fullName(fullName)
                .role(Role.PATIENT).status(UserStatus.ACTIVE).build();
    }

    private Appointment sampleAppointment(Long id, String code, User patientUser) {
        Patient patient = Patient.builder()
                .id(800L + id)
                .user(patientUser)
                .patientCode("PAT-" + id)
                .fullName(patientUser != null ? patientUser.getFullName() : "Khách vãng lai")
                .phone("0912345678")
                .build();
        TimeSlot slot = TimeSlot.builder()
                .id(900L + id)
                .slotDate(LocalDate.of(2026, 12, 21))
                .startTime(LocalTime.of(13, 30))
                .endTime(LocalTime.of(14, 0))
                .build();
        return Appointment.builder()
                .id(id)
                .appointmentCode(code)
                .patient(patient)
                .timeSlot(slot)
                .status(AppointmentStatus.CONFIRMED)
                .build();
    }
}
